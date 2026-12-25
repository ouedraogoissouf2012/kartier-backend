package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.StreamSupport;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Suivi GPS en temps réel (#11) sur l'application complète, avec un vrai serveur HTTP et un vrai client STOMP sur le
 * WebSocket brut {@code /ws/websocket} : CONNECT authentifié par JWT (#22), liste blanche des abonnements, diffusion
 * par le broker après publication REST, PostgreSQL migré par Flyway. L'horloge du contexte est réglable : l'intervalle
 * minimal entre deux positions se joue sans attendre.
 *
 * <p>Comme un client natif (#22) : le jeton est posé sur la poignée de main HTTP, que Spring Security authentifie, et
 * sur la trame CONNECT, qu'authentifie {@code AuthentificationStompInterceptor}.
 *
 * <p>Le broker simple n'accuse pas réception d'un SUBSCRIBE : avant de publier, le test attend que l'abonnement
 * figure dans le registre du broker lui-même, au lieu de dormir un temps arbitraire.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SuiviPositionWebSocketIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 9, 0);

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    /** Remplace l'horloge de {@code HorlogeConfig} pour ce contexte : même type, désignée prioritaire. */
    @TestConfiguration
    static class HorlogeReglable {
        @Bean
        @Primary
        HorlogeDeTest horlogeDeTest() {
            return new HorlogeDeTest(T0);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private HorlogeDeTest horloge;

    @Autowired
    private SimpleBrokerMessageHandler broker;

    @Autowired
    private ObjectMapper json;

    private WebSocketStompClient stomp;
    private final List<StompSession> sessions = new ArrayList<>();

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID demande;
    private String topic;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        demande = demande("EN_COURS");
        topic = "/topic/tracking." + demande;
        horloge.regler(T0);
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
    }

    @AfterEach
    void fermer() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
        stomp.stop();
    }

    @Test
    @DisplayName("le client abonné reçoit en temps réel la position publiée par le prestataire ; un refus ne diffuse rien")
    void leClientRecoitLaPosition() throws Exception {
        BlockingQueue<byte[]> recues = abonner(connecter(client.jeton()), topic);
        attendreAbonnes(topic, 1);

        // Refus avant toute position valide : s'ils diffusaient quoi que ce soit, ce serait le premier message reçu.
        assertThat(publier(tiers, demande, 5.30, -4.00).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(publier(client, demande, 5.30, -4.00).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(publier(prestataire, demande, 90.5, -4.00).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(publier(prestataire, demande, 5.30, -180.5).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<String> publiee = publier(prestataire, demande, 5.3364, -4.0267);
        assertThat(publiee.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode message = json.readTree(attendreMessage(recues));
        assertThat(champs(message)).containsExactly("demandeId", "latitude", "longitude", "recueLe");
        assertThat(message.get("demandeId").asText()).isEqualTo(demande.toString());
        assertThat(message.get("latitude").asDouble()).isEqualTo(5.3364);
        assertThat(message.get("longitude").asDouble()).isEqualTo(-4.0267);
        assertThat(message.get("recueLe").asText()).isEqualTo("2026-12-25T09:00:00");
        assertThat(message).isEqualTo(json.readTree(publiee.getBody()));

        // Moins de 2 s après : 429, rien de diffusé ; 2 s après : la nouvelle position arrive, et c'est la suivante reçue.
        horloge.regler(T0.plusSeconds(1));
        ResponseEntity<String> tropTot = publier(prestataire, demande, 5.3370, -4.0270);
        assertThat(tropTot.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(tropTot.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
        horloge.regler(T0.plusSeconds(2));
        assertThat(publier(prestataire, demande, 5.3380, -4.0280).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode suivante = json.readTree(attendreMessage(recues));
        assertThat(suivante.get("latitude").asDouble()).isEqualTo(5.3380);
        assertThat(suivante.get("recueLe").asText()).isEqualTo("2026-12-25T09:00:02");

        // Fin de l'intervention : plus rien n'est accepté ni diffusé.
        assertThat(changerStatut(prestataire, demande, "TERMINEE").getStatusCode()).isEqualTo(HttpStatus.OK);
        horloge.regler(T0.plusMinutes(1));
        assertThat(publier(prestataire, demande, 5.3390, -4.0290).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(recues.poll(1, SECONDS)).as("aucune diffusion après la fin de l'intervention").isNull();
    }

    @Test
    @DisplayName("un tiers et le prestataire ne peuvent pas s'abonner au suivi : session fermée par le serveur, aucun abonnement enregistré")
    void abonnementsRefuses() throws Exception {
        abonner(connecter(client.jeton()), topic);
        attendreAbonnes(topic, 1);

        for (Acteur refuse : List.of(tiers, prestataire)) {
            Connexion connexion = new Connexion();
            StompSession session = connecter(refuse.jeton(), connexion);
            abonner(session, topic);

            assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) pour %s", refuse).isNotNull();
            attendreDeconnexion(session);
        }

        assertThat(abonnes(topic)).as("seul le client est abonné").isEqualTo(1);
        assertThat(publier(prestataire, demande, 5.3364, -4.0267).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    @DisplayName("sans jeton valide : poignée de main HTTP refusée (403), ou trame CONNECT refusée (ERROR) ; aucun abonnement")
    void connexionSansJetonValide() throws Exception {
        String[][] cas = {
            {null, null},
            {"jeton-invalide", "jeton-invalide"},
            {client.jeton(), null},
            {client.jeton(), "jeton-invalide"},
        };
        for (String[] jetons : cas) {
            Connexion connexion = new Connexion();
            CompletableFuture<StompSession> futur = connecterAsync(jetons[0], jetons[1], connexion);

            assertThatThrownBy(() -> futur.get(10, SECONDS)).as("poignée de main %s, CONNECT %s", jetons[0], jetons[1])
                .isInstanceOf(ExecutionException.class);
            if (jetons[0] != null && !"jeton-invalide".equals(jetons[0])) {
                assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) au CONNECT %s", jetons[1]).isNotNull();
            }
        }
        assertThat(abonnes(topic)).isZero();
    }

    @Test
    @DisplayName("le client lui-même ne s'abonne qu'à la forme exacte : barre, joker, suffixe, majuscules sont refusés")
    void destinationsVoisinesRefusees() throws Exception {
        List<String> voisines = List.of(
            "/topic/tracking/" + demande,
            "/topic/tracking.*",
            "/topic/tracking." + demande + ".x",
            "/topic/tracking." + demande.toString().toUpperCase());
        for (String destination : voisines) {
            Connexion connexion = new Connexion();
            StompSession session = connecter(client.jeton(), connexion);
            abonner(session, destination);

            assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) pour %s", destination).isNotNull();
            attendreDeconnexion(session);
        }
        assertThat(abonnes(topic)).isZero();
    }

    @Test
    @DisplayName("SEND d'un client vers le topic de suivi : refusé, la fausse position n'atteint pas l'abonné")
    void sendRefuse() throws Exception {
        BlockingQueue<byte[]> recues = abonner(connecter(client.jeton()), topic);
        attendreAbonnes(topic, 1);

        Connexion connexion = new Connexion();
        StompSession emetteur = connecter(client.jeton(), connexion);
        String faussePosition = "{\"demandeId\":\"" + demande + "\",\"latitude\":0,\"longitude\":0}";
        emetteur.send(topic, faussePosition.getBytes(StandardCharsets.UTF_8));
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) du SEND").isNotNull();
        attendreDeconnexion(emetteur);

        assertThat(publier(prestataire, demande, 5.3364, -4.0267).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode premier = json.readTree(attendreMessage(recues));
        assertThat(premier.get("latitude").asDouble()).as("le premier message reçu est la vraie position").isEqualTo(5.3364);
    }

    // ---- Client STOMP ----

    private StompSession connecter(String jeton) throws Exception {
        return connecter(jeton, new Connexion());
    }

    private StompSession connecter(String jeton, Connexion connexion) throws Exception {
        StompSession session = connecterAsync(jeton, jeton, connexion).get(10, SECONDS);
        sessions.add(session);
        return session;
    }

    /** Jeton de la poignée de main HTTP et jeton de la trame CONNECT ; {@code null} : pas d'en-tête. */
    private CompletableFuture<StompSession> connecterAsync(String jetonPoigneeDeMain, String jetonConnect, Connexion connexion) {
        WebSocketHttpHeaders poigneeDeMain = new WebSocketHttpHeaders();
        if (jetonPoigneeDeMain != null) {
            poigneeDeMain.setBearerAuth(jetonPoigneeDeMain);
        }
        StompHeaders connect = new StompHeaders();
        if (jetonConnect != null) {
            connect.add("Authorization", "Bearer " + jetonConnect);
        }
        return stomp.connectAsync("ws://localhost:" + port + "/ws/websocket", poigneeDeMain, connect, connexion);
    }

    private static BlockingQueue<byte[]> abonner(StompSession session, String destination) {
        BlockingQueue<byte[]> recues = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                recues.add((byte[]) payload);
            }
        });
        return recues;
    }

    private static byte[] attendreMessage(BlockingQueue<byte[]> recues) throws InterruptedException {
        byte[] message = recues.poll(10, SECONDS);
        assertThat(message).as("message STOMP reçu dans le délai").isNotNull();
        return message;
    }

    private static void attendreDeconnexion(StompSession session) throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(10);
        while (session.isConnected() && System.nanoTime() < limite) {
            MILLISECONDS.sleep(20);
        }
        assertThat(session.isConnected()).as("session fermée par le serveur après ERROR").isFalse();
    }

    /** Nombre de sessions abonnées à {@code destination}, selon le registre du broker lui-même. */
    private int abonnes(String destination) {
        SimpMessageHeaderAccessor entetes = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        entetes.setDestination(destination);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
        return broker.getSubscriptionRegistry().findSubscriptions(message).size();
    }

    private void attendreAbonnes(String destination, int nombre) throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(10);
        while (abonnes(destination) < nombre && System.nanoTime() < limite) {
            MILLISECONDS.sleep(20);
        }
        assertThat(abonnes(destination)).as("abonnés enregistrés par le broker").isEqualTo(nombre);
    }

    /**
     * Enregistre les refus du serveur sur une connexion : trame ERROR, ou fermeture de la connexion. Spring envoie ERROR
     * puis ferme aussitôt la session ; en CI, une session a été fermée sans que la trame ERROR n'arrive (envoi probablement
     * resté en tampon dans la session décorée au moment de la fermeture). Ce qui est garanti, et vérifié à côté
     * ({@code attendreDeconnexion}, registre du broker), c'est la fermeture et l'absence d'abonnement.
     */
    private static final class Connexion extends StompSessionHandlerAdapter {

        private final BlockingQueue<String> refus = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            refus.add("ERROR : " + headers.getFirst("message"));
        }

        @Override
        public void handleException(StompSession session, StompCommand command, StompHeaders headers, byte[] payload,
                                    Throwable exception) {
            refus.add("exception : " + exception.getMessage());
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            refus.add("connexion fermée : " + exception.getClass().getSimpleName());
        }
    }

    // ---- HTTP ----

    private ResponseEntity<String> publier(Acteur acteur, UUID demandeId, double latitude, double longitude) {
        String corps = "{\"latitude\": " + latitude + ", \"longitude\": " + longitude + "}";
        return http.exchange("/api/v1/tracking/{id}/position", HttpMethod.POST, requete(acteur, corps), String.class, demandeId);
    }

    private ResponseEntity<String> changerStatut(Acteur acteur, UUID demandeId, String statut) {
        return http.exchange("/api/v1/demandes/{id}/statut", HttpMethod.PUT,
            requete(acteur, "{\"statut\": \"" + statut + "\"}"), String.class, demandeId);
    }

    private static HttpEntity<String> requete(Acteur acteur, String corps) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setBearerAuth(acteur.jeton());
        entetes.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(corps, entetes);
    }

    private static List<String> champs(JsonNode noeud) {
        return StreamSupport.stream(((Iterable<String>) noeud::fieldNames).spliterator(), false).toList();
    }

    // ---- Données ----

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private UUID demande(String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client.id(), prestataire.id(), "PLOMBERIE", "Fuite sous l'évier", statut);
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}

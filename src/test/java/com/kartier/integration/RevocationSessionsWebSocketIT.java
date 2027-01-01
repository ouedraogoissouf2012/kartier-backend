package com.kartier.integration;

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
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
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

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Révocation des sessions temps réel (#29) sur l'application complète, avec un vrai serveur HTTP et un vrai client STOMP sur
 * le WebSocket brut {@code /ws/websocket} : la session ouverte d'un compte désactivé est fermée par le serveur, un CONNECT
 * avec son jeton est refusé, et un SUBSCRIBE d'une session dont le compte a été désactivé (ou les jetons révoqués) en base
 * depuis le CONNECT est refusé. Avant #29, le jeton restait accepté et l'abonnement continuait de recevoir les positions.
 *
 * <p>Spring envoie ERROR puis ferme la session ; en CI, la trame ERROR peut ne pas arriver avant la fermeture (voir
 * {@code SuiviPositionWebSocketIT}). Ce qui est exigé : la fermeture, l'absence d'abonnement dans le registre du broker, et,
 * si la trame ERROR arrive, son motif.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RevocationSessionsWebSocketIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 26, 9, 0);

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
    private SimpUserRegistry utilisateursConnectes;

    private WebSocketStompClient stomp;
    private final List<StompSession> sessions = new ArrayList<>();

    private Acteur client;
    private Acteur prestataire;
    private Acteur admin;
    private String topic;
    private UUID demande;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        admin = acteur(UserRole.ADMIN);
        demande = demande();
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
    @DisplayName("désactivation par l'administrateur : la session ouverte est fermée par le serveur, son abonnement disparaît, "
        + "plus aucune position n'est reçue")
    void sessionOuverteFermeeALaDesactivation() throws Exception {
        Connexion connexion = new Connexion();
        StompSession session = connecter(client.jeton(), client.jeton(), connexion);
        BlockingQueue<byte[]> recues = abonner(session, topic);
        attendreAbonnes(topic, 1);
        attendreUtilisateurConnecte(client);

        assertThat(basculer(client).getStatusCode()).isEqualTo(HttpStatus.OK);

        attendreDeconnexion(session);
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus reçu").isNotNull().satisfiesAnyOf(
            refus -> assertThat(refus).isEqualTo("ERROR : Compte désactivé (COMPTE_DESACTIVE)"),
            refus -> assertThat(refus).startsWith("connexion fermée"));
        attendreAbonnes(topic, 0);
        assertThat(publier(prestataire, 5.3364, -4.0267).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(recues.poll(1, SECONDS)).as("aucune position après la désactivation").isNull();
    }

    @Test
    @DisplayName("CONNECT avec le jeton d'un compte désactivé : refusé (trame ERROR typée), aucun abonnement ; poignée de main "
        + "HTTP avec ce jeton : refusée")
    void connectRefuseApresDesactivation() throws Exception {
        assertThat(basculer(client).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Poignée de main authentifiée par un autre compte, actif : seule la trame CONNECT porte le jeton désactivé.
        Connexion connexion = new Connexion();
        CompletableFuture<StompSession> futur = connecterAsync(prestataire.jeton(), client.jeton(), connexion);
        assertThatThrownBy(() -> futur.get(10, SECONDS)).isInstanceOf(ExecutionException.class);
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus du CONNECT").isNotNull().satisfiesAnyOf(
            refus -> assertThat(refus).isEqualTo("ERROR : Compte désactivé (COMPTE_DESACTIVE)"),
            refus -> assertThat(refus).startsWith("connexion fermée"),
            refus -> assertThat(refus).startsWith("exception"));

        CompletableFuture<StompSession> poigneeDeMain = connecterAsync(client.jeton(), client.jeton(), new Connexion());
        assertThatThrownBy(() -> poigneeDeMain.get(10, SECONDS)).isInstanceOf(ExecutionException.class);
        assertThat(abonnes(topic)).isZero();
    }

    @Test
    @DisplayName("SUBSCRIBE d'une session dont le compte a été désactivé en base depuis le CONNECT : refusé, session fermée")
    void subscribeRefuseApresDesactivationEnBase() throws Exception {
        Connexion connexion = new Connexion();
        StompSession session = connecter(client.jeton(), client.jeton(), connexion);
        // Hors application : aucune fermeture n'est déclenchée, seul le contrôle du SUBSCRIBE peut refuser.
        jdbc.update("UPDATE users SET actif = FALSE WHERE id = ?", client.id());

        abonner(session, topic);

        attendreDeconnexion(session);
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus du SUBSCRIBE").isNotNull().satisfiesAnyOf(
            refus -> assertThat(refus).isEqualTo("ERROR : Compte désactivé (COMPTE_DESACTIVE)"),
            refus -> assertThat(refus).startsWith("connexion fermée"));
        assertThat(abonnes(topic)).isZero();
    }

    @Test
    @DisplayName("SUBSCRIBE d'une session ouverte avec un jeton révoqué depuis (nouvelle version des jetons) : refusé")
    void subscribeRefuseApresRevocation() throws Exception {
        Connexion connexion = new Connexion();
        StompSession session = connecter(client.jeton(), client.jeton(), connexion);
        jdbc.update("UPDATE users SET version_jetons = version_jetons + 1 WHERE id = ?", client.id());

        abonner(session, topic);

        attendreDeconnexion(session);
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus du SUBSCRIBE").isNotNull().satisfiesAnyOf(
            refus -> assertThat(refus).isEqualTo("ERROR : Session révoquée : veuillez vous reconnecter (SESSION_REVOQUEE)"),
            refus -> assertThat(refus).startsWith("connexion fermée"));
        assertThat(abonnes(topic)).isZero();
    }

    @Test
    @DisplayName("contre-épreuve : un compte actif à jour se connecte, s'abonne et reçoit les positions")
    void compteActifNonAffecte() throws Exception {
        BlockingQueue<byte[]> recues = abonner(connecter(client.jeton(), client.jeton(), new Connexion()), topic);
        attendreAbonnes(topic, 1);

        assertThat(publier(prestataire, 5.3364, -4.0267).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(recues.poll(10, SECONDS)).as("position reçue").isNotNull();
    }

    // ---- Client STOMP ----

    private StompSession connecter(String jetonPoigneeDeMain, String jetonConnect, Connexion connexion) throws Exception {
        StompSession session = connecterAsync(jetonPoigneeDeMain, jetonConnect, connexion).get(10, SECONDS);
        sessions.add(session);
        return session;
    }

    private CompletableFuture<StompSession> connecterAsync(String jetonPoigneeDeMain, String jetonConnect, Connexion connexion) {
        WebSocketHttpHeaders poigneeDeMain = new WebSocketHttpHeaders();
        poigneeDeMain.setBearerAuth(jetonPoigneeDeMain);
        StompHeaders connect = new StompHeaders();
        connect.add("Authorization", "Bearer " + jetonConnect);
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

    private static void attendreDeconnexion(StompSession session) throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(10);
        while (session.isConnected() && System.nanoTime() < limite) {
            MILLISECONDS.sleep(20);
        }
        assertThat(session.isConnected()).as("session fermée par le serveur").isFalse();
    }

    /** Le registre des utilisateurs connectés est alimenté à l'envoi de CONNECTED : on l'attend avant de désactiver. */
    private void attendreUtilisateurConnecte(Acteur acteur) throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(10);
        while (utilisateursConnectes.getUser(acteur.id().toString()) == null && System.nanoTime() < limite) {
            MILLISECONDS.sleep(20);
        }
        assertThat(utilisateursConnectes.getUser(acteur.id().toString())).as("session enregistrée").isNotNull();
    }

    private int abonnes(String destination) {
        SimpMessageHeaderAccessor entetes = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        entetes.setDestination(destination);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
        return broker.getSubscriptionRegistry().findSubscriptions(message).size();
    }

    private void attendreAbonnes(String destination, int nombre) throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(10);
        while (abonnes(destination) != nombre && System.nanoTime() < limite) {
            MILLISECONDS.sleep(20);
        }
        assertThat(abonnes(destination)).as("abonnés enregistrés par le broker").isEqualTo(nombre);
    }

    /** Refus du serveur sur une connexion : trame ERROR (message et code), exception, ou fermeture. */
    private static final class Connexion extends StompSessionHandlerAdapter {

        private final BlockingQueue<String> refus = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            refus.add("ERROR : " + headers.getFirst("message") + " (" + headers.getFirst("code") + ")");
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

    private ResponseEntity<String> basculer(Acteur compte) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setBearerAuth(admin.jeton());
        return http.exchange("/api/v1/admin/users/{id}/toggle-actif", HttpMethod.PUT, new HttpEntity<>(entetes), String.class,
            compte.id());
    }

    private ResponseEntity<String> publier(Acteur acteur, double latitude, double longitude) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setBearerAuth(acteur.jeton());
        entetes.setContentType(MediaType.APPLICATION_JSON);
        String corps = "{\"latitude\": " + latitude + ", \"longitude\": " + longitude + "}";
        return http.exchange("/api/v1/tracking/{id}/position", HttpMethod.POST, new HttpEntity<>(corps, entetes), String.class,
            demande);
    }

    // ---- Données ----

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        return new Acteur(id, jetons.generateToken(User.builder().id(id).email(email).role(role).build()));
    }

    private UUID demande() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client.id(), prestataire.id(), "PLOMBERIE", "Fuite sous l'évier", "EN_COURS");
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}

package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.StreamSupport;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chat (#30) sur l'application complète, avec un vrai serveur HTTP et un vrai client STOMP sur le WebSocket brut
 * {@code /ws/websocket} : ouverture de conversation, envoi par l'API REST, diffusion par le broker aux participants
 * abonnés, historique relu en base, et l'appartenance à la conversation exigée partout (REST et STOMP, #22).
 *
 * <p>Comme un client natif (#22) : le jeton est posé sur la poignée de main HTTP et sur la trame CONNECT. Le broker
 * simple n'accuse pas réception d'un SUBSCRIBE : avant d'envoyer, le test attend que l'abonnement figure dans le registre
 * du broker lui-même, au lieu de dormir un temps arbitraire.
 *
 * <p>Ne sont pas figés ici, car suivis par des issues ouvertes : le dernier message dans la liste des conversations
 * (#61), le contrôle du rôle à l'ouverture (#84), plusieurs conversations sans demande avec un même prestataire (#47).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatParcoursIT extends AvecPostgresReel {

    private static final String SECRET_JWT = secretAleatoire();

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> SECRET_JWT);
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
    private SimpleBrokerMessageHandler broker;

    @Autowired
    private ObjectMapper json;

    private WebSocketStompClient stomp;
    private final List<StompSession> sessions = new ArrayList<>();

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID conversation;
    private String topic;

    @BeforeEach
    void donnees() throws Exception {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        conversation = ouvrir(client, prestataire);
        topic = "/topic/conversation." + conversation;
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
    }

    @AfterEach
    void fermer() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
        stomp.stop();
    }

    @Test
    @DisplayName("ouverture : la même conversation pour le même couple, visible de ses deux participants et de personne d'autre")
    void ouverture() throws Exception {
        assertThat(ouvrir(client, prestataire)).as("rouvrir rend la conversation existante").isEqualTo(conversation);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conversations WHERE client_id = ? AND prestataire_id = ?",
            Integer.class, client.id(), prestataire.id())).isOne();

        assertThat(conversations(client)).containsExactly(conversation);
        assertThat(conversations(prestataire)).containsExactly(conversation);
        assertThat(conversations(tiers)).isEmpty();
    }

    @Test
    @DisplayName("échange : chaque message envoyé par l'API est enregistré, diffusé aux deux participants abonnés, puis relu dans "
        + "l'historique dans l'ordre d'envoi")
    void echange() throws Exception {
        BlockingQueue<byte[]> chezLeClient = abonner(connecter(client.jeton(), new Connexion()), topic);
        BlockingQueue<byte[]> chezLePrestataire = abonner(connecter(prestataire.jeton(), new Connexion()), topic);
        attendreAbonnes(topic, 2);

        JsonNode question = json.readTree(succes(envoyer(client, conversation, "Bonjour, êtes-vous disponible demain ?"),
            HttpStatus.CREATED));
        assertThat(question.get("conversationId").asText()).isEqualTo(conversation.toString());
        assertThat(question.get("auteurId").asText()).isEqualTo(client.id().toString());
        assertThat(question.get("contenu").asText()).isEqualTo("Bonjour, êtes-vous disponible demain ?");
        assertThat(question.get("type").asText()).isEqualTo("TEXT");
        assertThat(json.readTree(attendreMessage(chezLeClient))).isEqualTo(question);
        assertThat(json.readTree(attendreMessage(chezLePrestataire))).isEqualTo(question);

        JsonNode reponse = json.readTree(succes(envoyer(prestataire, conversation, "Oui, à partir de 9 h."), HttpStatus.CREATED));
        assertThat(json.readTree(attendreMessage(chezLeClient))).isEqualTo(reponse);
        assertThat(json.readTree(attendreMessage(chezLePrestataire))).isEqualTo(reponse);

        for (Acteur participant : List.of(client, prestataire)) {
            JsonNode historique = json.readTree(succes(lireHistorique(participant, conversation), HttpStatus.OK));
            assertThat(valeurs(historique, "id")).containsExactly(question.get("id").asText(), reponse.get("id").asText());
            assertThat(valeurs(historique, "auteurId")).containsExactly(client.id().toString(), prestataire.id().toString());
            assertThat(valeurs(historique, "contenu"))
                .containsExactly("Bonjour, êtes-vous disponible demain ?", "Oui, à partir de 9 h.");
        }
        assertThat(jdbc.queryForList("SELECT contenu FROM messages WHERE conversation_id = ? ORDER BY created_at", String.class,
            conversation)).containsExactly("Bonjour, êtes-vous disponible demain ?", "Oui, à partir de 9 h.");
    }

    @Test
    @DisplayName("un tiers n'entre pas dans la conversation : historique et envoi 403, comme pour une conversation inconnue, rien "
        + "n'est écrit ; son abonnement STOMP est refusé et sa session fermée")
    void tiersRefuse() throws Exception {
        succes(envoyer(client, conversation, "Message réservé au prestataire"), HttpStatus.CREATED);

        List<JsonNode> refus = List.of(
            erreur(lireHistorique(tiers, conversation), HttpStatus.FORBIDDEN, "ACCES_REFUSE"),
            erreur(lireHistorique(tiers, UUID.randomUUID()), HttpStatus.FORBIDDEN, "ACCES_REFUSE"),
            erreur(envoyer(tiers, conversation, "Intrusion"), HttpStatus.FORBIDDEN, "ACCES_REFUSE"),
            erreur(envoyer(tiers, UUID.randomUUID(), "Intrusion"), HttpStatus.FORBIDDEN, "ACCES_REFUSE"));
        assertThat(refus.stream().map(corps -> corps.get("message").asText()).toList()).containsOnly("Conversation inaccessible");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE conversation_id = ?", Integer.class, conversation))
            .isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE auteur_id = ?", Integer.class, tiers.id())).isZero();

        abonner(connecter(client.jeton(), new Connexion()), topic);
        attendreAbonnes(topic, 1);
        Connexion connexion = new Connexion();
        StompSession intrus = connecter(tiers.jeton(), connexion);
        abonner(intrus, topic);

        assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) de l'abonnement du tiers").isNotNull();
        attendreDeconnexion(intrus);
        assertThat(abonnes(topic)).as("seul le client est abonné").isOne();
    }

    @Test
    @DisplayName("SEND d'un participant vers le topic de la conversation : refusé, le faux message n'atteint pas l'autre "
        + "participant ; seul un message enregistré par l'API est diffusé")
    void sendRefuse() throws Exception {
        BlockingQueue<byte[]> chezLePrestataire = abonner(connecter(prestataire.jeton(), new Connexion()), topic);
        attendreAbonnes(topic, 1);

        Connexion connexion = new Connexion();
        StompSession emetteur = connecter(client.jeton(), connexion);
        String fauxMessage = "{\"conversationId\":\"%s\",\"auteurId\":\"%s\",\"contenu\":\"Faux message\"}"
            .formatted(conversation, prestataire.id());
        emetteur.send(topic, fauxMessage.getBytes(StandardCharsets.UTF_8));
        assertThat(connexion.refus.poll(10, SECONDS)).as("refus (ERROR ou fermeture) du SEND").isNotNull();
        attendreDeconnexion(emetteur);

        JsonNode vrai = json.readTree(succes(envoyer(client, conversation, "Vrai message"), HttpStatus.CREATED));
        assertThat(json.readTree(attendreMessage(chezLePrestataire))).as("le premier message reçu est le vrai").isEqualTo(vrai);
        assertThat(jdbc.queryForList("SELECT contenu FROM messages WHERE conversation_id = ?", String.class, conversation))
            .containsExactly("Vrai message");
    }

    // ---- Client STOMP ----

    private StompSession connecter(String jeton, Connexion connexion) throws Exception {
        WebSocketHttpHeaders poigneeDeMain = new WebSocketHttpHeaders();
        poigneeDeMain.setBearerAuth(jeton);
        StompHeaders connect = new StompHeaders();
        connect.add("Authorization", "Bearer " + jeton);
        StompSession session = stomp.connectAsync("ws://localhost:" + port + "/ws/websocket", poigneeDeMain, connect, connexion)
            .get(10, SECONDS);
        sessions.add(session);
        return session;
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
     * Enregistre les refus du serveur sur une connexion : trame ERROR, ou fermeture de la connexion. Spring envoie ERROR puis
     * ferme aussitôt la session ; la trame peut ne pas arriver avant la fermeture (constaté en CI pour le suivi, #11). Ce qui
     * est garanti, et vérifié à côté ({@code attendreDeconnexion}, registre du broker), c'est la fermeture et l'absence
     * d'abonnement.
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

    private UUID ouvrir(Acteur demandeur, Acteur prestataireVise) throws Exception {
        ResponseEntity<String> ouverte = http.exchange("/api/v1/chat/conversations?prestataireId={id}", HttpMethod.POST,
            requete(demandeur, null), String.class, prestataireVise.id());
        return UUID.fromString(json.readTree(succes(ouverte, HttpStatus.OK)).get("id").asText());
    }

    private List<UUID> conversations(Acteur acteur) throws Exception {
        JsonNode liste = json.readTree(succes(http.exchange("/api/v1/chat/conversations", HttpMethod.GET, requete(acteur, null),
            String.class), HttpStatus.OK));
        return valeurs(liste, "id").stream().map(UUID::fromString).toList();
    }

    private ResponseEntity<String> envoyer(Acteur auteur, UUID conversationId, String contenu) throws Exception {
        String corps = json.writeValueAsString(new EnvoiMessage(conversationId, contenu));
        return http.exchange("/api/v1/chat/messages", HttpMethod.POST, requete(auteur, corps), String.class);
    }

    private ResponseEntity<String> lireHistorique(Acteur lecteur, UUID conversationId) {
        return http.exchange("/api/v1/chat/conversations/{id}/messages", HttpMethod.GET, requete(lecteur, null), String.class,
            conversationId);
    }

    private static HttpEntity<String> requete(Acteur acteur, String corps) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setBearerAuth(acteur.jeton());
        if (corps != null) {
            entetes.setContentType(MediaType.APPLICATION_JSON);
        }
        return new HttpEntity<>(corps, entetes);
    }

    private static String succes(ResponseEntity<String> reponse, HttpStatus attendu) {
        assertThat(reponse.getStatusCode()).as("statut (corps : %s)", reponse.getBody()).isEqualTo(attendu);
        return reponse.getBody();
    }

    /** Vérifie la forme commune de l'erreur (ADR 0009) : statut, code, corrélation identique à l'en-tête. */
    private JsonNode erreur(ResponseEntity<String> reponse, HttpStatus statut, String code) throws Exception {
        JsonNode erreur = json.readTree(succes(reponse, statut));
        assertThat(erreur.get("status").asInt()).isEqualTo(statut.value());
        assertThat(erreur.get("code").asText()).isEqualTo(code);
        assertThat(erreur.get("correlationId").asText()).isNotBlank()
            .isEqualTo(reponse.getHeaders().getFirst("X-Correlation-Id"));
        return erreur;
    }

    private static List<String> valeurs(JsonNode liste, String champ) {
        assertThat(liste.isArray()).as("liste JSON").isTrue();
        return StreamSupport.stream(liste.spliterator(), false).map(element -> element.get(champ).asText()).toList();
    }

    // ---- Données ----

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, TRUE)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private static String secretAleatoire() {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    private record EnvoiMessage(UUID conversationId, String contenu) {
    }

    private record Acteur(UUID id, String jeton) {
    }
}

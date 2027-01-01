package com.kartier.integration;

import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Profil de production (#34) sur l'application complète, avec un vrai serveur HTTP : elle démarre avec les seules origines
 * de {@code KARTIER_CORS_ORIGINES} (https), applique cette liste au CORS de l'API ET à la poignée de main du WebSocket
 * (brut et SockJS), ne publie pas la documentation de l'API et journalise l'application en INFO.
 *
 * <p>Requêtes envoyées par le client HTTP du JDK ({@code java.net.http}) : il transmet l'en-tête {@code Origin} tel quel,
 * alors que {@code HttpURLConnection} (client par défaut de {@code TestRestTemplate}) le retire en silence (en-tête
 * restreint), ce qui ferait passer un refus pour une requête sans origine.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "KARTIER_CORS_ORIGINES=https://admin.exemple.ci,https://app.exemple.ci")
@ActiveProfiles("prod")
class ProfilProductionParcoursIT extends AvecPostgresReel {

    private static final String ADMIN_WEB = "https://admin.exemple.ci";
    private static final String APP_WEB = "https://app.exemple.ci";

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private Environment environnement;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10)).build();

    private String jetonClient;

    /** Un client avec deux demandes : la première page de taille 1 de ses demandes a une page suivante. */
    @BeforeEach
    void client() {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Client CORS", email, "!aucune-connexion", UserRole.CLIENT.name());
        LocalDateTime t = LocalDateTime.of(2026, 12, 20, 10, 0);
        for (int i = 0; i < 2; i++) {
            jdbc.update("INSERT INTO demandes (id, client_id, categorie, titre, statut, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), id, "PLOMBERIE", "Fuite " + i, "OUVERTE",
                t.plusMinutes(i), t.plusMinutes(i));
        }
        jetonClient = jetons.generateToken(User.builder().id(id).email(email).role(UserRole.CLIENT).build());
    }

    @Test
    @DisplayName("le profil prod seul est actif, et les journaux de l'application sont en INFO (pas de DEBUG)")
    void profilEtJournaux() {
        assertThat(environnement.getActiveProfiles()).containsExactly("prod");
        assertThat(LoggerFactory.getLogger("com.kartier").isInfoEnabled()).isTrue();
        assertThat(LoggerFactory.getLogger("com.kartier").isDebugEnabled()).isFalse();
    }

    // --- CORS de l'API ---------------------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {ADMIN_WEB, APP_WEB})
    @DisplayName("pré-vol d'une origine de KARTIER_CORS_ORIGINES : autorisé, en-têtes du client web exposés")
    void preVolAutorise(String origine) throws Exception {
        HttpResponse<String> reponse = preVol(origine);

        assertThat(reponse.statusCode()).isEqualTo(200);
        assertThat(entete(reponse, "Access-Control-Allow-Origin")).isEqualTo(origine);
        assertThat(entete(reponse, "Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(entete(reponse, "Access-Control-Allow-Methods")).contains("GET");
        assertThat(entete(reponse, "Access-Control-Allow-Headers")).containsIgnoringCase("authorization");
        assertThat(entete(reponse, "Access-Control-Expose-Headers")).contains("X-Curseur-Suivant", "X-Correlation-Id");
        assertThat(entete(reponse, "Vary")).contains("Origin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://intrus.exemple.ci", "http://localhost:4200", "http://admin.exemple.ci",
        "https://admin.exemple.ci.intrus.ci", "null"})
    @DisplayName("pré-vol d'une autre origine (dont celle du profil dev et la version http) : 403, aucun en-tête CORS")
    void preVolRefuse(String origine) throws Exception {
        HttpResponse<String> reponse = preVol(origine);

        assertThat(reponse.statusCode()).isEqualTo(403);
        assertThat(reponse.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    @DisplayName("requête du client web autorisé : servie, curseur de la page suivante lisible par le navigateur")
    void requeteAutorisee() throws Exception {
        HttpResponse<String> reponse = mesDemandes(ADMIN_WEB);

        assertThat(reponse.statusCode()).isEqualTo(200);
        assertThat(reponse.headers().firstValue("X-Curseur-Suivant")).isPresent();
        assertThat(entete(reponse, "Access-Control-Allow-Origin")).isEqualTo(ADMIN_WEB);
        assertThat(entete(reponse, "Access-Control-Expose-Headers")).contains("X-Curseur-Suivant", "X-Correlation-Id");
    }

    @Test
    @DisplayName("requête d'une origine étrangère, même avec un jeton valide : 403, rien n'est servi")
    void requeteRefusee() throws Exception {
        HttpResponse<String> reponse = mesDemandes("https://intrus.exemple.ci");

        assertThat(reponse.statusCode()).isEqualTo(403);
        assertThat(reponse.body()).doesNotContain("Fuite");
        assertThat(reponse.headers().firstValue("X-Curseur-Suivant")).isEmpty();
    }

    @Test
    @DisplayName("requête sans origine (application mobile, appel serveur à serveur) : servie, sans en-tête CORS")
    void requeteSansOrigine() throws Exception {
        HttpResponse<String> reponse = mesDemandes(null);

        assertThat(reponse.statusCode()).isEqualTo(200);
        assertThat(reponse.body()).contains("Fuite");
        assertThat(reponse.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    // --- WebSocket : même liste ------------------------------------------------------------------------------------------

    @Test
    @DisplayName("poignée de main du WebSocket brut : origine de la liste acceptée (101), autre origine refusée (403)")
    void poigneeDeMainWebSocket() throws Exception {
        assertThat(poigneeDeMain(ADMIN_WEB)).isEqualTo(101);
        assertThat(poigneeDeMain(APP_WEB)).isEqualTo(101);
        assertThat(poigneeDeMain("https://intrus.exemple.ci")).isEqualTo(403);
        assertThat(poigneeDeMain("http://localhost:4200")).isEqualTo(403);
        assertThat(poigneeDeMain("http://admin.exemple.ci")).isEqualTo(403);
    }

    @Test
    @DisplayName("poignée de main sans origine (application mobile) : acceptée")
    void poigneeDeMainSansOrigine() throws Exception {
        assertThat(poigneeDeMain(null)).isEqualTo(101);
    }

    @Test
    @DisplayName("SockJS (/ws/info, repli des navigateurs) : origine de la liste servie avec ses en-têtes CORS, autre refusée")
    void sockJs() throws Exception {
        HttpResponse<String> autorisee = envoyer(get("/ws/info", ADMIN_WEB).header("Authorization", "Bearer " + jetonClient));
        HttpResponse<String> refusee =
            envoyer(get("/ws/info", "https://intrus.exemple.ci").header("Authorization", "Bearer " + jetonClient));

        assertThat(autorisee.statusCode()).isEqualTo(200);
        assertThat(entete(autorisee, "Access-Control-Allow-Origin")).isEqualTo(ADMIN_WEB);
        assertThat(refusee.statusCode()).isEqualTo(403);
        assertThat(refusee.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    // --- Documentation de l'API ------------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html"})
    @DisplayName("documentation de l'API (OpenAPI, Swagger UI) absente en production : 404")
    void documentationAbsente(String chemin) throws Exception {
        HttpResponse<String> reponse = envoyer(get(chemin, null));

        assertThat(reponse.statusCode()).isEqualTo(404);
        assertThat(reponse.body()).doesNotContain("openapi", "swagger-ui");
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private HttpResponse<String> preVol(String origine) throws IOException, InterruptedException {
        return envoyer(HttpRequest.newBuilder(uri("/api/v1/demandes/mes-demandes"))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", origine)
            .header("Access-Control-Request-Method", "GET")
            .header("Access-Control-Request-Headers", "authorization"));
    }

    private HttpResponse<String> mesDemandes(String origine) throws IOException, InterruptedException {
        return envoyer(get("/api/v1/demandes/mes-demandes?taille=1", origine).header("Authorization", "Bearer " + jetonClient));
    }

    private HttpRequest.Builder get(String chemin, String origine) {
        HttpRequest.Builder requete = HttpRequest.newBuilder(uri(chemin)).GET();
        return origine == null ? requete : requete.header("Origin", origine);
    }

    private HttpResponse<String> envoyer(HttpRequest.Builder requete) throws IOException, InterruptedException {
        return http.send(requete.timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String chemin) {
        return URI.create("http://localhost:" + port + chemin);
    }

    /** Toutes les valeurs d'un en-tête, jointes (un en-tête peut être répété ou porter une liste). */
    private static String entete(HttpResponse<?> reponse, String nom) {
        return String.join(", ", reponse.headers().allValues(nom));
    }

    /** Statut de la poignée de main de {@code /ws/websocket} (le jeton est exigé par la sécurité, comme pour le mobile). */
    private int poigneeDeMain(String origine) throws InterruptedException, TimeoutException, ExecutionException {
        WebSocket.Builder poigneeDeMain = http.newWebSocketBuilder().header("Authorization", "Bearer " + jetonClient);
        if (origine != null) {
            poigneeDeMain.header("Origin", origine);
        }
        try {
            WebSocket ws = poigneeDeMain.buildAsync(URI.create("ws://localhost:" + port + "/ws/websocket"), new WebSocket.Listener() {
            }).get(20, SECONDS);
            ws.abort();
            return 101;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException refus) {
                return refus.getResponse().statusCode();
            }
            throw e;
        }
    }
}

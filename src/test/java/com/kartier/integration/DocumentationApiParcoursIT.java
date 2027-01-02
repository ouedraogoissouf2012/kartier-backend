package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le contrat publié déclare bien le schéma de sécurité que les contrôleurs référencent (#37). Les tests unitaires de
 * {@code DocumentationSecuriteOpenApi} prouvent la transformation ; celui-ci prouve le résultat tel qu'un lecteur —
 * ou Swagger UI — le reçoit réellement, sur une application entière en profil dev.
 *
 * <p>Sans le schéma, Swagger UI n'affiche aucun bouton « Authorize » et rien n'échoue : ni au démarrage, ni dans les
 * autres tests. C'est précisément ce silence que ce parcours supprime.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
class DocumentationApiParcoursIT extends AvecPostgresReel {

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10)).build();

    private final ObjectMapper json = new ObjectMapper();

    private HttpResponse<String> obtenir(String chemin) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + chemin)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("le document publié déclare bearerAuth en HTTP bearer JWT")
    void schemaPublie() throws Exception {
        HttpResponse<String> reponse = obtenir("/v3/api-docs");
        assertThat(reponse.statusCode()).isEqualTo(200);

        JsonNode schema = json.readTree(reponse.body()).path("components").path("securitySchemes").path("bearerAuth");
        assertThat(schema.isMissingNode()).as("sans ce schéma, aucun bouton « Authorize »").isFalse();
        assertThat(schema.path("type").asText()).isEqualTo("http");
        assertThat(schema.path("scheme").asText()).isEqualTo("bearer");
        assertThat(schema.path("bearerFormat").asText()).isEqualTo("JWT");
    }

    @Test
    @DisplayName("une opération protégée référence le schéma, et l'inscription publique n'exige rien")
    void exigencesParOperation() throws Exception {
        JsonNode document = json.readTree(obtenir("/v3/api-docs").body());

        JsonNode protegee = document.path("paths").path("/api/v1/admin/users").path("get").path("security");
        assertThat(protegee.isArray()).as("GET /admin/users doit exiger un jeton").isTrue();
        assertThat(protegee.toString()).contains("bearerAuth");

        // Le schéma n'est PAS posé en exigence globale : les points d'entrée publics doivent le rester (#37).
        JsonNode publique = document.path("paths").path("/api/v1/auth/register").path("post").path("security");
        assertThat(publique.isMissingNode() || publique.isEmpty())
            .as("l'inscription est publique : aucune exigence de sécurité ne doit y figurer")
            .isTrue();
    }

    @Test
    @DisplayName("Swagger UI est servi en profil dev : la page qui porte le bouton répond")
    void interfaceServie() throws Exception {
        assertThat(obtenir("/swagger-ui/index.html").statusCode()).isEqualTo(200);
    }
}

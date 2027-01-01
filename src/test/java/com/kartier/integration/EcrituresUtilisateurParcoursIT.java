package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.in.AmorcerAdministrateurUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Chaque écriture d'un utilisateur existant ne change en base que les colonnes qu'elle vise (#26), sur l'application
 * complète : vrais jetons JWT, contrôleurs, use cases, adapters JPA (l'adapter fusionne une entité reconstruite depuis le
 * domaine : un champ perdu par le domaine serait écrit tel quel) et PostgreSQL migré par Flyway.
 *
 * <p>La ligne entière de {@code users} est relue en JDBC avant et après l'écriture ({@code SELECT *}) : toute colonne
 * de la table compte, y compris une colonne que le domaine ou le mapper ne connaîtraient pas. En plus des colonnes
 * visées, seule {@code updated_at} change, et seulement quand la ligne change (horodatage d'Hibernate). Chaque compte
 * est créé avec toutes ses colonnes renseignées, dates à la microseconde comprises, et les deux valeurs de chaque
 * statut sont jouées : un statut remis à sa valeur par défaut ne passe pas inaperçu.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EcrituresUtilisateurParcoursIT extends AvecPostgresReel {

    private static final LocalDateTime CREE_LE = LocalDateTime.of(2026, 1, 10, 9, 0, 0, 123_456_000);
    private static final LocalDateTime MODIFIE_LE = LocalDateTime.of(2026, 6, 1, 9, 0, 0, 654_321_000);
    private static final String MOT_DE_PASSE_ADMIN = "Phrase-de-passe-du-test-26";
    /** Version des jetons de départ, différente du défaut de la table (0) : une remise à zéro ne passe pas inaperçue. */
    private static final int VERSION_DEPART = 5;

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private AmorcerAdministrateurUseCase amorcerAdministrateur;

    @Autowired
    private PasswordEncoder encodeur;

    private UUID quartier;
    private UUID autreQuartier;
    private String jetonAdmin;

    @BeforeEach
    void donnees() {
        quartier = quartier();
        autreQuartier = quartier();
        jetonAdmin = jeton(compte(UserRole.ADMIN, true, false));
    }

    @ParameterizedTest(name = "actif={0}, vérifié={1}")
    @CsvSource({"true, true", "true, false"})
    @DisplayName("PUT /users/me : seuls nom, téléphone, photo, quartier (et updated_at) changent en base")
    void modifierLeProfil(boolean actif, boolean verifie) throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, actif, verifie);
        Map<String, Object> avant = ligne(id);

        modifierProfil(id, """
            {"nom": "Yao Kouassi-Bamba", "telephone": "0102030405", "photoUrl": "https://cdn.example.test/neuve.jpg",
             "quartierId": "%s"}""".formatted(autreQuartier))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nom").value("Yao Kouassi-Bamba"));

        Map<String, Object> apres = ligne(id);
        assertThat(colonnesModifiees(avant, apres))
            .containsExactlyInAnyOrder("nom", "telephone", "photo_url", "quartier_id", "updated_at");
        assertThat(apres.get("nom")).isEqualTo("Yao Kouassi-Bamba");
        assertThat(apres.get("telephone")).isEqualTo("0102030405");
        assertThat(apres.get("photo_url")).isEqualTo("https://cdn.example.test/neuve.jpg");
        assertThat(apres.get("quartier_id")).isEqualTo(autreQuartier);
        assertThat(apres.get("actif")).isEqualTo(actif);
        assertThat(apres.get("verifie")).isEqualTo(verifie);
        assertThat(horodatage(apres, "updated_at")).isAfter(MODIFIE_LE);
    }

    @ParameterizedTest(name = "vérifié={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("PUT /users/me d'un compte désactivé : refusé (403 COMPTE_DESACTIVE, #29), la ligne est strictement identique")
    void modifierLeProfilDUnCompteDesactive(boolean verifie) throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, false, verifie);
        Map<String, Object> avant = ligne(id);

        modifierProfil(id, "{\"nom\": \"Yao Kouassi-Bamba\"}")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("COMPTE_DESACTIVE"));

        assertThat(colonnesModifiees(avant, ligne(id))).isEmpty();
    }

    @Test
    @DisplayName("PUT /users/me sans aucun champ : la ligne est strictement identique, updated_at compris")
    void modifierLeProfilSansChamp() throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, true, true);
        Map<String, Object> avant = ligne(id);

        modifierProfil(id, "{}").andExpect(status().isOk());

        assertThat(colonnesModifiees(avant, ligne(id))).isEmpty();
    }

    @Test
    @DisplayName("PUT /users/me refusé (corps invalide) : la ligne est strictement identique")
    void modifierLeProfilRefuse() throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, true, true);
        Map<String, Object> avant = ligne(id);

        modifierProfil(id, "{\"nom\": \"Y\"}").andExpect(status().isBadRequest());

        assertThat(colonnesModifiees(avant, ligne(id))).isEmpty();
    }

    @ParameterizedTest(name = "{0}, vérifié={1}")
    @CsvSource({"PRESTATAIRE, true", "PRESTATAIRE, false", "CLIENT, true", "CLIENT, false"})
    @DisplayName("toggle-actif : seules l'activation et la version des jetons (et updated_at) changent ; deux bascules rendent "
        + "la ligne d'origine, version des jetons avancée de deux (#29)")
    void basculerLActivation(UserRole role, boolean verifie) throws Exception {
        UUID id = compte(role, true, verifie);
        Map<String, Object> avant = ligne(id);

        basculer(id, "toggle-actif").andExpect(status().isOk())
            .andExpect(jsonPath("$.actif").value(false))
            .andExpect(jsonPath("$.verifie").value(verifie))
            .andExpect(jsonPath("$.createdAt").value("2026-01-10T09:00:00.123456"));

        Map<String, Object> desactive = ligne(id);
        assertThat(colonnesModifiees(avant, desactive)).containsExactlyInAnyOrder("actif", "version_jetons", "updated_at");
        assertThat(desactive.get("actif")).isEqualTo(false);
        assertThat(desactive.get("version_jetons")).isEqualTo(VERSION_DEPART + 1);
        assertThat(horodatage(desactive, "updated_at")).isAfter(MODIFIE_LE);

        basculer(id, "toggle-actif").andExpect(status().isOk()).andExpect(jsonPath("$.actif").value(true));

        assertThat(colonnesModifiees(avant, ligne(id))).containsExactly("updated_at", "version_jetons");
        assertThat(ligne(id).get("version_jetons")).isEqualTo(VERSION_DEPART + 2);
    }

    @Test
    @DisplayName("toggle-actif refusé sur un administrateur : 403 typé (#28), la ligne est strictement identique")
    void basculerLActivationDUnAdministrateurRefuse() throws Exception {
        UUID id = compte(UserRole.ADMIN, true, true);
        Map<String, Object> avant = ligne(id);

        basculer(id, "toggle-actif").andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCES_REFUSE"))
            .andExpect(jsonPath("$.message").value("Le statut d'un administrateur ne peut pas être modifié"));

        assertThat(colonnesModifiees(avant, ligne(id))).isEmpty();
    }

    @ParameterizedTest(name = "actif={0}, vérifié={1}")
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    @DisplayName("toggle-verifie : seule la vérification (et updated_at) change ; deux bascules rendent la ligne d'origine")
    void basculerLaVerification(boolean actif, boolean verifie) throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, actif, verifie);
        Map<String, Object> avant = ligne(id);

        basculer(id, "toggle-verifie").andExpect(status().isOk())
            .andExpect(jsonPath("$.verifie").value(!verifie))
            .andExpect(jsonPath("$.actif").value(actif))
            .andExpect(jsonPath("$.createdAt").value("2026-01-10T09:00:00.123456"));

        Map<String, Object> bascule = ligne(id);
        assertThat(colonnesModifiees(avant, bascule)).containsExactlyInAnyOrder("verifie", "updated_at");
        assertThat(bascule.get("verifie")).isEqualTo(!verifie);

        basculer(id, "toggle-verifie").andExpect(status().isOk());

        assertThat(colonnesModifiees(avant, ligne(id))).containsExactly("updated_at");
    }

    @ParameterizedTest(name = "vérifié={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("amorçage d'un administrateur verrouillé : seuls l'activation, le mot de passe et la version des jetons (et "
        + "updated_at) changent")
    void reactiverUnAdministrateurVerrouille(boolean verifie) {
        UUID id = compte(UserRole.ADMIN, false, verifie);
        String email = (String) ligne(id).get("email");
        Map<String, Object> avant = ligne(id);

        assertThat(amorcerAdministrateur.execute(new AmorcerAdministrateurUseCase.Command(email, MOT_DE_PASSE_ADMIN)))
            .isEqualTo(AmorcerAdministrateurUseCase.Resultat.REACTIVE);

        Map<String, Object> apres = ligne(id);
        assertThat(colonnesModifiees(avant, apres)).containsExactlyInAnyOrder("actif", "password", "version_jetons", "updated_at");
        assertThat(apres.get("actif")).isEqualTo(true);
        assertThat(apres.get("version_jetons")).as("jetons émis avec l'ancien mot de passe révoqués").isEqualTo(VERSION_DEPART + 1);
        assertThat(encodeur.matches(MOT_DE_PASSE_ADMIN, (String) apres.get("password"))).isTrue();
    }

    @Test
    @DisplayName("Trust Score d'un prestataire vérifié : la métrique « vérification » reste à 100 après PUT /users/me et toggle-actif")
    void trustScoreConserveLaVerification() throws Exception {
        UUID id = compte(UserRole.PRESTATAIRE, true, true);
        assertThat(verification(id)).isEqualByComparingTo("100");

        modifierProfil(id, "{\"nom\": \"Yao K.\"}").andExpect(status().isOk());
        assertThat(verification(id)).isEqualByComparingTo("100");

        basculer(id, "toggle-actif").andExpect(status().isOk());
        basculer(id, "toggle-actif").andExpect(status().isOk());
        assertThat(verification(id)).isEqualByComparingTo("100");

        // Contre-épreuve : la métrique suit bien la vérification quand elle change vraiment.
        basculer(id, "toggle-verifie").andExpect(status().isOk());
        assertThat(verification(id)).isEqualByComparingTo("0");
    }

    private ResultActions modifierProfil(UUID id, String corps) throws Exception {
        return mvc.perform(put("/api/v1/users/me")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(id))
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private ResultActions basculer(UUID id, String action) throws Exception {
        return mvc.perform(put("/api/v1/admin/users/{id}/" + action, id)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonAdmin));
    }

    private BigDecimal verification(UUID prestataire) throws Exception {
        JsonNode score = json.readTree(mvc.perform(get("/api/v1/prestataires/{id}/trust-score", prestataire)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(prestataire)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString());
        for (JsonNode metrique : score.get("metriques")) {
            if ("VERIFICATION".equals(metrique.get("code").asText())) {
                return metrique.get("valeur").decimalValue();
            }
        }
        throw new AssertionError("métrique VERIFICATION absente : " + score);
    }

    /** La ligne entière, telle que PostgreSQL la rend : aucune colonne n'échappe à la comparaison. */
    private Map<String, Object> ligne(UUID id) {
        return jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);
    }

    private static Set<String> colonnesModifiees(Map<String, Object> avant, Map<String, Object> apres) {
        assertThat(apres.keySet()).isEqualTo(avant.keySet());
        return avant.keySet().stream()
            .filter(colonne -> !Objects.equals(avant.get(colonne), apres.get(colonne)))
            .collect(Collectors.toCollection(TreeSet::new));
    }

    private static LocalDateTime horodatage(Map<String, Object> ligne, String colonne) {
        return ((Timestamp) ligne.get(colonne)).toLocalDateTime();
    }

    /** Un compte dont chaque colonne est renseignée, avec une valeur différente du défaut de la table. */
    private UUID compte(UserRole role, boolean actif, boolean verifie) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, nom, email, telephone, password, role, photo_url, quartier_id, actif, verifie,
                                   version_jetons, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            id, "Compte " + role, id + "@example.test", "0700000026", "!aucune-connexion", role.name(),
            "https://cdn.example.test/" + id + ".jpg", quartier, actif, verifie, VERSION_DEPART,
            Timestamp.valueOf(CREE_LE), Timestamp.valueOf(MODIFIE_LE));
        return id;
    }

    /** Quartier isolé (75° S) et de petit rayon : il ne rejoint ni la zone ni le rayon maximal des autres tests. */
    private UUID quartier() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, 'Test 26', -75.0, 0.0, 0.5)",
            id, "Quartier " + id);
        return id;
    }

    private String jeton(UUID id) {
        Map<String, Object> compte = ligne(id);
        return jetons.generateToken(User.builder()
            .id(id)
            .email((String) compte.get("email"))
            .role(UserRole.valueOf((String) compte.get("role")))
            .versionJetons((Integer) compte.get("version_jetons"))
            .build());
    }
}

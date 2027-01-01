package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Parcours d'une demande et boîte de notifications (#30) sur l'application complète : vrais jetons JWT, filtre de
 * sécurité, contrôleurs, use cases, adapters JPA, PostgreSQL migré par Flyway. On y vérifie ce que les tests isolés ne
 * voient pas : la notification est écrite avec le changement de statut, la requête de « tout lire » ne touche que les
 * notifications de l'appelant, un refus n'écrit rien (ni statut ni notification).
 *
 * <p>La base est partagée par tous les {@code *IT} et rien n'y est effacé : chaque test crée ses propres comptes et ne lit
 * que leurs demandes et leurs notifications.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DemandesEtNotificationsParcoursIT extends AvecPostgresReel {

    private static final String SECRET_JWT = secretAleatoire();

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> SECRET_JWT);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private ObjectMapper json;

    private Acteur client;
    private Acteur prestataire;
    private Acteur autrePrestataire;
    private Acteur tiers;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        autrePrestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
    }

    @Test
    @DisplayName("parcours d'une demande : listes et boîtes vides, création, prestataire prévenu, acceptation puis fin, client "
        + "prévenu à chaque étape ; chacun ne voit que ses demandes")
    void parcoursDUneDemande() throws Exception {
        assertThat(appel(get("/api/v1/demandes/mes-demandes"), client, null, 200)).isEmpty();
        assertThat(appel(get("/api/v1/demandes/recues"), prestataire, null, 200)).isEmpty();
        assertThat(appel(get("/api/v1/notifications"), prestataire, null, 200)).isEmpty();
        assertThat(nonLues(prestataire)).isZero();

        JsonNode creee = appel(post("/api/v1/demandes"), client, corpsDemande(prestataire, "Fuite sous l'évier"), 201);
        UUID demande = UUID.fromString(creee.get("id").asText());
        assertThat(creee.get("statut").asText()).isEqualTo("OUVERTE");
        assertThat(creee.get("clientId").asText()).isEqualTo(client.id().toString());
        assertThat(creee.get("prestataireId").asText()).isEqualTo(prestataire.id().toString());

        assertThat(ids(appel(get("/api/v1/demandes/mes-demandes"), client, null, 200))).containsExactly(demande);
        assertThat(ids(appel(get("/api/v1/demandes/recues"), prestataire, null, 200))).containsExactly(demande);
        assertThat(appel(get("/api/v1/demandes/recues"), autrePrestataire, null, 200)).isEmpty();
        assertThat(appel(get("/api/v1/demandes/mes-demandes"), tiers, null, 200)).isEmpty();

        JsonNode boite = appel(get("/api/v1/notifications"), prestataire, null, 200);
        assertThat(titres(boite)).containsExactly("Nouvelle demande");
        assertThat(champs(boite.get(0))).containsExactlyInAnyOrder("id", "titre", "message", "lue", "createdAt");
        assertThat(boite.get(0).get("message").asText()).isEqualTo("Vous avez reçu une nouvelle demande : Fuite sous l'évier");
        assertThat(boite.get(0).get("lue").asBoolean()).isFalse();
        assertThat(nonLues(prestataire)).isOne();
        assertThat(nonLues(client)).isZero();
        assertThat(nonLues(autrePrestataire)).isZero();

        changerStatut(prestataire, demande, "EN_COURS", 200);
        assertThat(titres(appel(get("/api/v1/notifications"), client, null, 200))).containsExactly("Demande acceptée");
        changerStatut(prestataire, demande, "TERMINEE", 200);

        JsonNode boiteDuClient = appel(get("/api/v1/notifications"), client, null, 200);
        assertThat(titres(boiteDuClient)).as("la plus récente d'abord").containsExactly("Demande terminée", "Demande acceptée");
        assertThat(boiteDuClient.get(0).get("message").asText()).isEqualTo("Demande terminée : Fuite sous l'évier");
        assertThat(nonLues(client)).isEqualTo(2);
        assertThat(titres(appel(get("/api/v1/notifications"), prestataire, null, 200)))
            .as("le prestataire n'est pas prévenu de ses propres actions").containsExactly("Nouvelle demande");
        assertThat(statutEnBase(demande)).isEqualTo("TERMINEE");
        assertThat(appel(get("/api/v1/demandes/mes-demandes"), client, null, 200).get(0).get("statut").asText())
            .isEqualTo("TERMINEE");
    }

    @Test
    @DisplayName("changements de statut refusés : tiers (comme une demande inconnue) et transition réservée 403, transition "
        + "impossible 409 ; statut inchangé, personne n'est prévenu")
    void changementsDeStatutRefuses() throws Exception {
        UUID demande = creer(client, prestataire, "Prise électrique arrachée");

        JsonNode inconnue = erreur(statut(UUID.randomUUID()), tiers, corpsStatut("ANNULEE"), 403, "ACCES_REFUSE");
        JsonNode dAutrui = erreur(statut(demande), tiers, corpsStatut("ANNULEE"), 403, "ACCES_REFUSE");
        assertThat(dAutrui.get("message").asText()).isEqualTo("Demande inaccessible").isEqualTo(inconnue.get("message").asText());
        assertThat(erreur(statut(demande), autrePrestataire, corpsStatut("EN_COURS"), 403, "ACCES_REFUSE").get("message").asText())
            .isEqualTo("Demande inaccessible");
        assertThat(erreur(statut(demande), client, corpsStatut("EN_COURS"), 403, "ACCES_REFUSE").get("message").asText())
            .isEqualTo("Le client de la demande ne peut pas l'accepter");
        assertThat(erreur(statut(demande), client, corpsStatut("TERMINEE"), 409, "TRANSITION_STATUT_INVALIDE").get("message").asText())
            .isEqualTo("Une demande ouverte ne peut pas être terminée");
        assertThat(erreur(statut(demande), prestataire, corpsStatut("OUVERTE"), 409, "TRANSITION_STATUT_INVALIDE").get("message").asText())
            .isEqualTo("Cette demande est déjà ouverte");

        assertThat(statutEnBase(demande)).isEqualTo("OUVERTE");
        assertThat(titresEnBase(client)).isEmpty();
        assertThat(titresEnBase(prestataire)).containsExactly("Nouvelle demande");
        assertThat(titresEnBase(autrePrestataire)).isEmpty();
        assertThat(titresEnBase(tiers)).isEmpty();

        changerStatut(client, demande, "ANNULEE", 200);
        assertThat(titres(appel(get("/api/v1/notifications"), prestataire, null, 200)))
            .containsExactly("Demande annulée", "Nouvelle demande");
        assertThat(erreur(statut(demande), prestataire, corpsStatut("EN_COURS"), 409, "TRANSITION_STATUT_INVALIDE").get("message").asText())
            .isEqualTo("Cette demande est annulée : son statut ne peut plus changer");
        assertThat(statutEnBase(demande)).isEqualTo("ANNULEE");
        assertThat(titresEnBase(client)).isEmpty();
    }

    @Test
    @DisplayName("notifications : chacun ne lit que les siennes, la plus récente d'abord ; « tout lire » ne marque que celles de "
        + "l'appelant, remet son compteur à zéro et peut être rejoué")
    void notifications() throws Exception {
        UUID premiere = creer(client, prestataire, "Première demande");
        creer(client, prestataire, "Seconde demande");
        creer(client, autrePrestataire, "Demande pour un autre");

        JsonNode boite = appel(get("/api/v1/notifications"), prestataire, null, 200);
        assertThat(messages(boite)).containsExactly(
            "Vous avez reçu une nouvelle demande : Seconde demande",
            "Vous avez reçu une nouvelle demande : Première demande");
        assertThat(lues(boite)).containsExactly(false, false);
        assertThat(nonLues(prestataire)).isEqualTo(2);
        JsonNode boiteDeLAutre = appel(get("/api/v1/notifications"), autrePrestataire, null, 200);
        assertThat(messages(boiteDeLAutre)).containsExactly("Vous avez reçu une nouvelle demande : Demande pour un autre");
        assertThat(ids(boite)).doesNotContainAnyElementsOf(ids(boiteDeLAutre));

        appel(put("/api/v1/notifications/lire-toutes"), prestataire, null, 204);

        assertThat(nonLues(prestataire)).isZero();
        JsonNode luesParLePrestataire = appel(get("/api/v1/notifications"), prestataire, null, 200);
        assertThat(ids(luesParLePrestataire)).containsExactlyElementsOf(ids(boite));
        assertThat(lues(luesParLePrestataire)).containsExactly(true, true);
        assertThat(nonLues(autrePrestataire)).as("« tout lire » ne touche pas les notifications d'un autre").isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND NOT lue", Integer.class,
            autrePrestataire.id())).isOne();

        changerStatut(client, premiere, "ANNULEE", 200);
        JsonNode apresAnnulation = appel(get("/api/v1/notifications"), prestataire, null, 200);
        assertThat(titres(apresAnnulation)).containsExactly("Demande annulée", "Nouvelle demande", "Nouvelle demande");
        assertThat(lues(apresAnnulation)).containsExactly(false, true, true);
        assertThat(nonLues(prestataire)).isOne();

        appel(put("/api/v1/notifications/lire-toutes"), prestataire, null, 204);
        appel(put("/api/v1/notifications/lire-toutes"), prestataire, null, 204);
        assertThat(nonLues(prestataire)).isZero();
        appel(put("/api/v1/notifications/lire-toutes"), tiers, null, 204);
        assertThat(nonLues(tiers)).isZero();
        assertThat(nonLues(autrePrestataire)).isOne();
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private UUID creer(Acteur auteur, Acteur prestataireVise, String titre) throws Exception {
        return UUID.fromString(appel(post("/api/v1/demandes"), auteur, corpsDemande(prestataireVise, titre), 201).get("id").asText());
    }

    private void changerStatut(Acteur acteur, UUID demande, String cible, int statutAttendu) throws Exception {
        JsonNode modifiee = appel(statut(demande), acteur, corpsStatut(cible), statutAttendu);
        assertThat(modifiee.get("statut").asText()).isEqualTo(cible);
    }

    private static MockHttpServletRequestBuilder statut(UUID demande) {
        return put("/api/v1/demandes/{id}/statut", demande);
    }

    private static String corpsDemande(Acteur prestataireVise, String titre) {
        return "{\"prestataireId\": \"%s\", \"categorie\": \"PLOMBERIE\", \"titre\": \"%s\"}".formatted(prestataireVise.id(), titre);
    }

    private static String corpsStatut(String cible) {
        return "{\"statut\": \"" + cible + "\"}";
    }

    private long nonLues(Acteur acteur) throws Exception {
        JsonNode compteur = appel(get("/api/v1/notifications/count"), acteur, null, 200);
        assertThat(champs(compteur)).containsExactly("nonLues");
        return compteur.get("nonLues").asLong();
    }

    private String statutEnBase(UUID demande) {
        return jdbc.queryForObject("SELECT statut FROM demandes WHERE id = ?", String.class, demande);
    }

    private List<String> titresEnBase(Acteur acteur) {
        return jdbc.queryForList("SELECT titre FROM notifications WHERE user_id = ? ORDER BY created_at", String.class, acteur.id());
    }

    /** Exécute la requête et vérifie le statut ; rend le corps JSON ({@code null} si la réponse n'en a pas). */
    private JsonNode appel(MockHttpServletRequestBuilder requete, Acteur acteur, String corps, int statut) throws Exception {
        MvcResult resultat = executer(requete, acteur, corps);
        String contenu = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", contenu).isEqualTo(statut);
        return contenu.isEmpty() ? null : json.readTree(contenu);
    }

    /** Exécute la requête et vérifie la forme commune de l'erreur (ADR 0009) : statut, code, corrélation de l'en-tête. */
    private JsonNode erreur(MockHttpServletRequestBuilder requete, Acteur acteur, String corps, int statut, String code)
        throws Exception {
        MvcResult resultat = executer(requete, acteur, corps);
        String contenu = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", contenu).isEqualTo(statut);
        JsonNode erreur = json.readTree(contenu);
        assertThat(erreur.get("status").asInt()).isEqualTo(statut);
        assertThat(erreur.get("code").asText()).isEqualTo(code);
        assertThat(erreur.get("correlationId").asText()).isNotBlank()
            .isEqualTo(resultat.getResponse().getHeader("X-Correlation-Id"));
        return erreur;
    }

    private MvcResult executer(MockHttpServletRequestBuilder requete, Acteur acteur, String corps) throws Exception {
        requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton());
        if (corps != null) {
            requete.contentType(MediaType.APPLICATION_JSON).content(corps);
        }
        return mvc.perform(requete).andReturn();
    }

    private static List<UUID> ids(JsonNode liste) {
        return elements(liste).stream().map(element -> UUID.fromString(element.get("id").asText())).toList();
    }

    private static List<String> titres(JsonNode liste) {
        return elements(liste).stream().map(element -> element.get("titre").asText()).toList();
    }

    private static List<String> messages(JsonNode liste) {
        return elements(liste).stream().map(element -> element.get("message").asText()).toList();
    }

    private static List<Boolean> lues(JsonNode liste) {
        return elements(liste).stream().map(element -> element.get("lue").asBoolean()).toList();
    }

    private static List<JsonNode> elements(JsonNode liste) {
        assertThat(liste.isArray()).as("liste JSON").isTrue();
        return StreamSupport.stream(liste.spliterator(), false).toList();
    }

    private static List<String> champs(JsonNode noeud) {
        return StreamSupport.stream(((Iterable<String>) noeud::fieldNames).spliterator(), false).toList();
    }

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

    private record Acteur(UUID id, String jeton) {
    }
}

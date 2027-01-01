package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.PagesHttp;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Nombre d'instructions SQL par requête HTTP sur chaque endpoint de liste (#31), sur l'application complète (vrais jetons,
 * filtre de sécurité, contrôleur, use case, adapter, PostgreSQL migré par Flyway). Chaque liste est lue avec {@value #N}
 * éléments, puis avec {@value #N} de plus : une lecture élément par élément (N+1) se voit à la croissance du nombre
 * d'instructions préparées ({@link Statistics#getPrepareStatementCount()}). Les éléments ont chacun un interlocuteur
 * distinct (prestataire, client, évaluateur) : le cache de premier niveau de la transaction ne masque rien.
 *
 * <p>Seule la constance est exigée ici : le nombre exact d'instructions d'une requête HTTP comprend aussi ce que fait la
 * sécurité (#29 y ajoute la relecture de l'état du compte). Le nombre exact de chaque lecture est fixé par les tests
 * d'intégration des adapters ({@code DemandePersistenceAdapterIT}, {@code ConversationPersistenceAdapterIT},
 * {@code ProfilePersistenceAdapterIT}). Chaque mesure est écrite sur la sortie standard ({@code [mesure #31]}) avant d'être
 * vérifiée : le tableau « avant / après » de la PR en est tiré. Le contenu des réponses (noms des interlocuteurs compris)
 * est vérifié à chaque lecture.
 *
 * <p>Les données sont insérées en JDBC (ce test mesure des lectures) ; la base est partagée avec les autres tests
 * d'intégration, si bien que les listes globales (utilisateurs, files d'examen des administrateurs) contiennent aussi leurs
 * données. Depuis la pagination (#32), ces listes globales sont mesurées par pages <b>pleines</b> de N puis de 2N éléments
 * ({@code taille}) : une page par défaut, bornée à 50, serait pleine aux deux mesures et masquerait une lecture élément par
 * élément. La présence des éléments de ce test y est vérifiée en lisant toute la liste, page après page.
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class RequetesParListeParcoursIT extends AvecPostgresReel {

    /** Taille du premier lot ; le second en ajoute autant. */
    private static final int N = 4;

    /** Point isolé (océan Austral) : seuls les services de ce test sont dans le rayon de la recherche. */
    private static final double LATITUDE_ISOLEE = -54.42;
    private static final double LONGITUDE_ISOLEE = 3.36;

    /** Passée : les évaluations insérées sont déjà révélées (#7) à l'heure de la lecture. */
    private static final LocalDateTime ORIGINE = LocalDateTime.of(2019, 3, 1, 8, 0);

    private final AtomicInteger horodatages = new AtomicInteger();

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
    private EntityManagerFactory entityManagerFactory;

    @Test
    @DisplayName("GET /demandes/mes-demandes : nombre d'instructions constant, noms du client et de chaque prestataire")
    void mesDemandes() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Map<UUID, String> prestataires = new HashMap<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur prestataire = acteur(UserRole.PRESTATAIRE);
                prestataires.put(demande(client, prestataire, "OUVERTE"), prestataire.nom());
            }
        };

        lot.run();
        Mesure n = mesurer(client, "/api/v1/demandes/mes-demandes");
        lot.run();
        Mesure deuxN = mesurer(client, "/api/v1/demandes/mes-demandes");

        rapporter("GET /demandes/mes-demandes", n, deuxN);
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode demande : mesure.corps()) {
                assertThat(demande.get("clientNom").asText()).isEqualTo(client.nom());
                assertThat(demande.get("prestataireNom").asText())
                    .isEqualTo(prestataires.get(UUID.fromString(demande.get("id").asText())));
            }
        }
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N demandes = avec N demandes").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /demandes/recues : nombre d'instructions constant, noms du prestataire et de chaque client")
    void demandesRecues() throws Exception {
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        Map<UUID, String> clients = new HashMap<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur client = acteur(UserRole.CLIENT);
                clients.put(demande(client, prestataire, "EN_COURS"), client.nom());
            }
        };

        lot.run();
        Mesure n = mesurer(prestataire, "/api/v1/demandes/recues");
        lot.run();
        Mesure deuxN = mesurer(prestataire, "/api/v1/demandes/recues");

        rapporter("GET /demandes/recues", n, deuxN);
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode demande : mesure.corps()) {
                assertThat(demande.get("prestataireNom").asText()).isEqualTo(prestataire.nom());
                assertThat(demande.get("clientNom").asText())
                    .isEqualTo(clients.get(UUID.fromString(demande.get("id").asText())));
            }
        }
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N demandes = avec N demandes").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /chat/conversations : nombre d'instructions constant, noms des deux participants de chaque conversation")
    void conversations() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Map<UUID, String> prestataires = new HashMap<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur prestataire = acteur(UserRole.PRESTATAIRE);
                prestataires.put(conversation(client, prestataire), prestataire.nom());
            }
        };

        lot.run();
        Mesure n = mesurer(client, "/api/v1/chat/conversations");
        lot.run();
        Mesure deuxN = mesurer(client, "/api/v1/chat/conversations");

        rapporter("GET /chat/conversations", n, deuxN);
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode conversation : mesure.corps()) {
                assertThat(conversation.get("clientNom").asText()).isEqualTo(client.nom());
                assertThat(conversation.get("prestataireNom").asText())
                    .isEqualTo(prestataires.get(UUID.fromString(conversation.get("id").asText())));
            }
        }
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N conversations = avec N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /chat/conversations/{id}/messages : nombre d'instructions constant, nom de l'auteur de chaque message")
    void messages() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        UUID conversation = conversation(client, prestataire);
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                message(conversation, i % 2 == 0 ? client : prestataire);
            }
        };
        String url = "/api/v1/chat/conversations/" + conversation + "/messages";

        lot.run();
        Mesure n = mesurer(client, url);
        lot.run();
        Mesure deuxN = mesurer(client, url);

        rapporter("GET /chat/conversations/{id}/messages", n, deuxN);
        Map<String, String> noms = Map.of(client.id().toString(), client.nom(), prestataire.id().toString(), prestataire.nom());
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode message : mesure.corps()) {
                assertThat(message.get("auteurNom").asText()).isEqualTo(noms.get(message.get("auteurId").asText()));
            }
        }
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N messages = avec N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /notifications : nombre d'instructions constant")
    void notifications() throws Exception {
        Acteur destinataire = acteur(UserRole.CLIENT);
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                jdbc.update("INSERT INTO notifications (id, user_id, titre, message, created_at) VALUES (?, ?, ?, ?, ?)",
                    UUID.randomUUID(), destinataire.id(), "Avis " + i, "Message de mesure " + i,
                    Timestamp.valueOf(horodatage()));
            }
        };

        lot.run();
        Mesure n = mesurer(destinataire, "/api/v1/notifications");
        lot.run();
        Mesure deuxN = mesurer(destinataire, "/api/v1/notifications");

        rapporter("GET /notifications", n, deuxN);
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N notifications = avec N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /services/search : nombre d'instructions constant, nom de chaque prestataire")
    void recherche() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        UUID quartier = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude) VALUES (?, ?, ?, ?, ?)",
            quartier, "Quartier isolé", "Mesure", LATITUDE_ISOLEE, LONGITUDE_ISOLEE);
        Map<UUID, String> prestataires = new HashMap<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur prestataire = acteur(UserRole.PRESTATAIRE);
                jdbc.update("UPDATE users SET quartier_id = ? WHERE id = ?", quartier, prestataire.id());
                prestataires.put(service(prestataire), prestataire.nom());
            }
        };
        String url = "/api/v1/services/search?lat=" + LATITUDE_ISOLEE + "&lon=" + LONGITUDE_ISOLEE + "&rayon=5";

        lot.run();
        Mesure n = mesurer(client, url);
        lot.run();
        Mesure deuxN = mesurer(client, url);

        rapporter("GET /services/search", n, deuxN);
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode service : mesure.corps()) {
                assertThat(service.get("prestataireNom").asText())
                    .isEqualTo(prestataires.get(UUID.fromString(service.get("id").asText())));
            }
        }
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N services = avec N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /users/{id}/profile : nombre d'instructions constant, nom de chaque évaluateur")
    void profil() throws Exception {
        Acteur lecteur = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        Map<String, String> evaluateurs = new HashMap<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur client = acteur(UserRole.CLIENT);
                UUID demande = demande(client, prestataire, "TERMINEE");
                UUID evaluation = UUID.randomUUID();
                LocalDateTime notee = horodatage();
                jdbc.update("""
                    INSERT INTO evaluations (id, demande_id, evaluateur_id, evalue_id, note, commentaire, created_at, revealed_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    evaluation, demande, client.id(), prestataire.id(), (short) (1 + i % 5), "Avis " + i,
                    Timestamp.valueOf(notee), Timestamp.valueOf(notee));
                evaluateurs.put(evaluation.toString(), client.nom());
                service(prestataire);
            }
        };
        String url = "/api/v1/users/" + prestataire.id() + "/profile";

        lot.run();
        Mesure n = mesurerObjet(lecteur, url);
        lot.run();
        Mesure deuxN = mesurerObjet(lecteur, url);

        rapporter("GET /users/{id}/profile", n, deuxN);
        for (Mesure mesure : List.of(n, deuxN)) {
            for (JsonNode evaluation : mesure.corps().get("evaluations")) {
                assertThat(evaluation.get("evaluateurNom").asText()).isEqualTo(evaluateurs.get(evaluation.get("id").asText()));
            }
        }
        assertThat(n.corps().get("evaluations")).hasSize(N);
        assertThat(n.corps().get("services")).hasSize(N);
        assertThat(deuxN.corps().get("evaluations")).hasSize(2 * N);
        assertThat(deuxN.corps().get("services")).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N évaluations et services = avec N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /admin/users : nombre d'instructions constant")
    void utilisateursAdmin() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN);
        List<String> inscrits = new ArrayList<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                inscrits.add(acteur(UserRole.CLIENT).id().toString());
            }
        };

        lot.run();
        Mesure n = mesurer(admin, "/api/v1/admin/users?taille=" + N);
        lot.run();
        Mesure deuxN = mesurer(admin, "/api/v1/admin/users?taille=" + 2 * N);

        rapporter("GET /admin/users", n, deuxN);
        assertThat(ids(n.corps())).as("les N inscriptions les plus récentes").containsExactlyInAnyOrderElementsOf(inscrits.subList(0, N));
        assertThat(ids(deuxN.corps())).as("les 2N inscriptions les plus récentes").containsExactlyInAnyOrderElementsOf(inscrits);
        assertThat(deuxN.instructions()).as("instructions avec une page de 2N comptes = de N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /admin/kyc : nombre d'instructions constant")
    void dossiersKycAdmin() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN);
        List<String> prestataires = new ArrayList<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur prestataire = acteur(UserRole.PRESTATAIRE);
                jdbc.update("""
                    INSERT INTO kyc_dossiers (prestataire_id, statut, cle_document, type_document, soumis_le)
                    VALUES (?, 'PENDING', ?, 'PDF', ?)""",
                    prestataire.id(), UUID.randomUUID().toString(), Timestamp.valueOf(horodatage()));
                prestataires.add(prestataire.id().toString());
            }
        };

        lot.run();
        Mesure n = mesurer(admin, "/api/v1/admin/kyc?taille=" + N);
        lot.run();
        Mesure deuxN = mesurer(admin, "/api/v1/admin/kyc?taille=" + 2 * N);

        rapporter("GET /admin/kyc", n, deuxN);
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(PagesHttp.toutes(mvc, json, "/api/v1/admin/kyc", admin.jeton()).stream()
            .map(dossier -> dossier.get("prestataireId").asText()).toList()).containsAll(prestataires);
        assertThat(deuxN.instructions()).as("instructions avec une page de 2N dossiers = de N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /admin/disputes : nombre d'instructions constant")
    void litigesAdmin() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN);
        List<String> litiges = new ArrayList<>();
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                Acteur client = acteur(UserRole.CLIENT);
                UUID demande = demande(client, acteur(UserRole.PRESTATAIRE), "TERMINEE");
                UUID litige = UUID.randomUUID();
                LocalDateTime ouvert = horodatage();
                jdbc.update("""
                    INSERT INTO disputes (id, demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                          mediation_le, mediation_demandee_par)
                    VALUES (?, ?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', ?, 'MEDIATION', ?, ?, 'AUTEUR')""",
                    litige, demande, client.id(), "Litige de mesure " + i, Timestamp.valueOf(ouvert),
                    Timestamp.valueOf(ouvert.plusHours(1)));
                litiges.add(litige.toString());
            }
        };

        lot.run();
        Mesure n = mesurer(admin, "/api/v1/admin/disputes?taille=" + N);
        lot.run();
        Mesure deuxN = mesurer(admin, "/api/v1/admin/disputes?taille=" + 2 * N);

        rapporter("GET /admin/disputes", n, deuxN);
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(PagesHttp.toutes(mvc, json, "/api/v1/admin/disputes", admin.jeton()))
            .extracting(litige -> litige.get("id").asText()).containsAll(litiges);
        assertThat(deuxN.instructions()).as("instructions avec une page de 2N litiges = de N").isEqualTo(n.instructions());
    }

    @Test
    @DisplayName("GET /demandes/{id}/devis : nombre d'instructions constant")
    void devis() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        UUID demande = demande(client, prestataire, "OUVERTE");
        // Un seul devis actif par demande (V13) : les autres sont refusés.
        Runnable lot = () -> {
            for (int i = 0; i < N; i++) {
                LocalDateTime propose = horodatage();
                jdbc.update("""
                    INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le,
                                       cloture_le)
                    VALUES (?, ?, ?, ?, ?, 'REFUSE', ?, ?, ?)""",
                    UUID.randomUUID(), demande, prestataire.id(), 10_000L + i, "Devis de mesure " + i,
                    Timestamp.valueOf(propose), Timestamp.valueOf(propose.plusDays(7)), Timestamp.valueOf(propose.plusHours(2)));
            }
        };
        String url = "/api/v1/demandes/" + demande + "/devis";

        lot.run();
        Mesure n = mesurer(client, url);
        lot.run();
        Mesure deuxN = mesurer(client, url);

        rapporter("GET /demandes/{id}/devis", n, deuxN);
        assertThat(n.corps()).hasSize(N);
        assertThat(deuxN.corps()).hasSize(2 * N);
        assertThat(deuxN.instructions()).as("instructions avec 2N devis = avec N").isEqualTo(n.instructions());
    }

    private Mesure mesurer(Acteur acteur, String url) throws Exception {
        Mesure mesure = mesurerObjet(acteur, url);
        assertThat(mesure.corps().isArray()).as("%s rend une liste", url).isTrue();
        return mesure;
    }

    private Mesure mesurerObjet(Acteur acteur, String url) throws Exception {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        String corps = mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long instructions = statistiques.getPrepareStatementCount();
        return new Mesure(instructions, json.readTree(corps));
    }

    private static void rapporter(String endpoint, Mesure n, Mesure deuxN) {
        System.out.printf("[mesure #31] %-40s N=%d : %d instructions ; 2N=%d : %d instructions%n",
            endpoint, N, n.instructions(), 2 * N, deuxN.instructions());
    }

    private static List<String> ids(JsonNode liste) {
        return StreamSupport.stream(liste.spliterator(), false).map(element -> element.get("id").asText()).toList();
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        String nom = role.name().charAt(0) + role.name().substring(1).toLowerCase() + " " + id.toString().substring(0, 8);
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, true)",
            id, nom, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, nom, jeton);
    }

    private UUID demande(Acteur client, Acteur prestataire, String statut) {
        UUID id = UUID.randomUUID();
        LocalDateTime creee = horodatage();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', ?, ?, ?, ?)""",
            id, client.id(), prestataire.id(), "Demande de mesure", statut, Timestamp.valueOf(creee), Timestamp.valueOf(creee));
        return id;
    }

    private UUID conversation(Acteur client, Acteur prestataire) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO conversations (id, client_id, prestataire_id, created_at) VALUES (?, ?, ?, ?)",
            id, client.id(), prestataire.id(), Timestamp.valueOf(horodatage()));
        return id;
    }

    private void message(UUID conversation, Acteur auteur) {
        jdbc.update("INSERT INTO messages (id, conversation_id, auteur_id, type, contenu, created_at) VALUES (?, ?, ?, 'TEXT', ?, ?)",
            UUID.randomUUID(), conversation, auteur.id(), "Bonjour", Timestamp.valueOf(horodatage()));
    }

    private UUID service(Acteur prestataire) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO services_offerts (id, prestataire_id, categorie, titre, tarif, disponible, created_at)
            VALUES (?, ?, 'PLOMBERIE', 'Réparation de fuite', 15000, true, ?)""",
            id, prestataire.id(), Timestamp.valueOf(horodatage()));
        return id;
    }

    /** Dates toutes distinctes : l'ordre de chaque liste est déterminé. */
    private LocalDateTime horodatage() {
        return ORIGINE.plusMinutes(horodatages.incrementAndGet());
    }

    private record Acteur(UUID id, String nom, String jeton) {
    }

    private record Mesure(long instructions, JsonNode corps) {
    }
}

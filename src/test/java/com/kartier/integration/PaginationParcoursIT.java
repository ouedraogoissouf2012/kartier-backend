package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Pagination des listes de bout en bout (#32, ADR 0013), sur l'application complète (vrais jetons, filtre de sécurité,
 * contrôleurs, use cases, adapters, PostgreSQL migré par Flyway) :
 * <ul>
 *   <li>chaque liste, lue page après page en suivant {@code X-Curseur-Suivant}, rend exactement les éléments et l'ordre de
 *       la requête SQL équivalente (dates égales comprises), sans doublon ni oubli ; la dernière page n'a pas d'en-tête ;</li>
 *   <li>la page suivante coûte autant d'instructions SQL que la première (règle de #31, ADR 0012) ;</li>
 *   <li>un client qui n'envoie rien reçoit les 50 premiers éléments ; les anciens paramètres de l'historique
 *       ({@code page=0&size=50}, le mobile) rendent la même page, désormais les messages les plus récents ;</li>
 *   <li>un élément ajouté entre deux pages ne décale rien (ce que ferait un {@code OFFSET}) ;</li>
 *   <li>les refus sont des 400 typés, y compris un curseur forgé dont la date dépasse ce que PostgreSQL compare.</li>
 * </ul>
 * Les listes globales (comptes, files d'examen) contiennent aussi les données des autres tests : leur oracle est la table
 * entière.
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class PaginationParcoursIT extends AvecPostgresReel {

    private static final String ENTETE = "X-Curseur-Suivant";
    private static final LocalDateTime ORIGINE = LocalDateTime.of(2020, 6, 1, 8, 0, 0, 500_000_000);

    private final AtomicInteger minutes = new AtomicInteger();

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

    // --- Chaque liste, page après page ---------------------------------------------------------------------------------

    @Test
    @DisplayName("mes demandes et demandes reçues : pages de 2, ordre SQL (dates égales comprises), sans doublon ni oubli")
    void demandes() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        LocalDateTime egale = horodatage();
        for (int i = 0; i < 3; i++) {
            demande(client, prestataire, egale);
        }
        demande(client, acteur(UserRole.PRESTATAIRE), horodatage());
        demande(acteur(UserRole.CLIENT), prestataire, horodatage());
        demande(acteur(UserRole.CLIENT), acteur(UserRole.PRESTATAIRE), egale);

        exigerParcours(client, "/api/v1/demandes/mes-demandes", "id",
            ids("SELECT id FROM demandes WHERE client_id = ? ORDER BY created_at DESC, id DESC", client.id()));
        exigerParcours(prestataire, "/api/v1/demandes/recues", "id",
            ids("SELECT id FROM demandes WHERE prestataire_id = ? ORDER BY created_at DESC, id DESC", prestataire.id()));
    }

    @Test
    @DisplayName("conversations : client des unes, prestataire des autres, dates égales ; pages de 2 sans doublon ni oubli")
    void conversations() throws Exception {
        Acteur moi = acteur(UserRole.CLIENT);
        LocalDateTime egale = horodatage();
        for (int i = 0; i < 3; i++) {
            conversation(moi, acteur(UserRole.PRESTATAIRE), egale);
        }
        conversation(acteur(UserRole.CLIENT), moi, egale);
        conversation(acteur(UserRole.CLIENT), moi, horodatage());
        conversation(acteur(UserRole.CLIENT), acteur(UserRole.PRESTATAIRE), egale);

        exigerParcours(moi, "/api/v1/chat/conversations", "id", ids(
            "SELECT id FROM conversations WHERE client_id = ? OR prestataire_id = ? ORDER BY created_at DESC, id DESC",
            moi.id(), moi.id()));
    }

    @Test
    @DisplayName("notifications et devis d'une demande : pages de 2 sans doublon ni oubli")
    void notificationsEtDevis() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        LocalDateTime egale = horodatage();
        for (int i = 0; i < 4; i++) {
            notification(client, i < 3 ? egale : horodatage());
        }
        notification(prestataire, egale);
        UUID demande = demande(client, prestataire, horodatage());
        for (int i = 0; i < 4; i++) {
            devis(demande, prestataire, i < 2 ? egale : horodatage(), "REMPLACE");
        }
        devis(demande, prestataire, horodatage(), "PROPOSE");

        exigerParcours(client, "/api/v1/notifications", "id",
            ids("SELECT id FROM notifications WHERE user_id = ? ORDER BY created_at DESC, id DESC", client.id()));
        exigerParcours(client, "/api/v1/demandes/" + demande + "/devis", "id",
            ids("SELECT id FROM devis WHERE demande_id = ? ORDER BY propose_le DESC, id DESC", demande));
    }

    @Test
    @DisplayName("listes globales de l'administration : la table entière, dans l'ordre SQL, sans doublon ni oubli")
    void listesAdministration() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN);
        LocalDateTime egale = horodatage();
        for (int i = 0; i < 3; i++) {
            dossierKyc(acteur(UserRole.PRESTATAIRE), egale);
            litigeEnMediation(egale);
        }

        exigerParcours(admin, "/api/v1/admin/users", "id",
            ids("SELECT id FROM users ORDER BY created_at DESC, id DESC"), 50);
        exigerParcours(admin, "/api/v1/admin/kyc", "prestataireId",
            ids("SELECT prestataire_id FROM kyc_dossiers WHERE statut = 'PENDING' ORDER BY soumis_le, prestataire_id"), 50);
        exigerParcours(admin, "/api/v1/admin/disputes", "id", ids(
            "SELECT id FROM disputes WHERE statut IN ('MEDIATION', 'ARBITRATION') ORDER BY ouvert_le, id"), 50);
    }

    // --- Historique des messages -------------------------------------------------------------------------------------------

    @Test
    @DisplayName("historique de 55 messages : sans paramètre, les 50 PLUS RÉCENTS dans l'ordre chronologique et un curseur ; la "
        + "page suivante, les 5 plus anciens ; page=0&size=50 (le mobile) : la même première page")
    void historique() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        UUID conversation = conversation(client, prestataire, horodatage());
        for (int i = 0; i < 55; i++) {
            message(conversation, i % 2 == 0 ? client : prestataire, horodatage());
        }
        List<String> chronologique = ids("SELECT id FROM messages WHERE conversation_id = ? ORDER BY created_at, id", conversation);
        String url = "/api/v1/chat/conversations/" + conversation + "/messages";

        Page premiere = lire(client, get(url));
        Page mobile = lire(prestataire, get(url).param("page", "0").param("size", "50"));
        Page suivante = lire(client, get(url).param("curseur", premiere.curseur()));

        assertThat(premiere.valeurs("id")).as("les 50 plus récents, du plus ancien au plus récent")
            .isEqualTo(chronologique.subList(5, 55));
        assertThat(premiere.curseur()).isNotNull();
        assertThat(mobile.corps()).isEqualTo(premiere.corps());
        assertThat(mobile.curseur()).isEqualTo(premiere.curseur());
        assertThat(suivante.valeurs("id")).as("les 5 plus anciens, du plus ancien au plus récent")
            .isEqualTo(chronologique.subList(0, 5));
        assertThat(suivante.curseur()).isNull();
    }

    @Test
    @DisplayName("historique par pages de 2, dates égales comprises : chaque page chronologique, ensemble sans doublon ni oubli")
    void historiqueParPages() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        Acteur prestataire = acteur(UserRole.PRESTATAIRE);
        UUID conversation = conversation(client, prestataire, horodatage());
        LocalDateTime egale = horodatage();
        for (int i = 0; i < 4; i++) {
            message(conversation, i % 2 == 0 ? client : prestataire, egale);
        }
        message(conversation, client, horodatage());
        List<String> recentsDAbord = ids(
            "SELECT id FROM messages WHERE conversation_id = ? ORDER BY created_at DESC, id DESC", conversation);
        String url = "/api/v1/chat/conversations/" + conversation + "/messages";

        List<Page> pages = parcourir(prestataire, url, 2);

        assertThat(pages).extracting(page -> page.valeurs("id").size()).containsExactly(2, 2, 1);
        List<String> lus = new ArrayList<>();
        for (Page page : pages) {
            List<String> chronologique = page.valeurs("id");
            List<String> aRebours = new ArrayList<>(chronologique);
            Collections.reverse(aRebours);
            lus.addAll(aRebours);
        }
        assertThat(lus).isEqualTo(recentsDAbord);
        assertThat(pages).extracting(Page::instructions).as("chaque page coûte autant que la première").containsOnly(
            pages.get(0).instructions());
    }

    // --- Bornes, stabilité, refus ----------------------------------------------------------------------------------------

    @Test
    @DisplayName("51 notifications : sans paramètre, 50 et un curseur ; taille=100, les 51 et aucun en-tête ; taille=51 non plus")
    void tailleParDefautEtMaximale() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        for (int i = 0; i < 51; i++) {
            notification(client, horodatage());
        }

        Page parDefaut = lire(client, get("/api/v1/notifications"));
        Page maximale = lire(client, get("/api/v1/notifications").param("taille", "100"));
        Page exacte = lire(client, get("/api/v1/notifications").param("taille", "51"));

        assertThat(parDefaut.valeurs("id")).hasSize(50);
        assertThat(parDefaut.curseur()).isNotNull();
        assertThat(maximale.valeurs("id")).hasSize(51);
        assertThat(maximale.curseur()).isNull();
        assertThat(exacte.valeurs("id")).hasSize(51);
        assertThat(exacte.curseur()).as("page exactement pleine : rien ne suit").isNull();
        assertThat(parDefaut.instructions()).isEqualTo(maximale.instructions());
    }

    @Test
    @DisplayName("une notification arrivée entre deux pages ne décale rien : la page 2 reprend après la page 1, ni doublon ni oubli")
    void stableAuxInsertions() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        for (int i = 0; i < 4; i++) {
            notification(client, horodatage());
        }
        List<String> avant = ids("SELECT id FROM notifications WHERE user_id = ? ORDER BY created_at DESC, id DESC", client.id());

        Page page1 = lire(client, get("/api/v1/notifications").param("taille", "2"));
        notification(client, horodatage());
        Page page2 = lire(client, get("/api/v1/notifications").param("taille", "2").param("curseur", page1.curseur()));

        assertThat(page1.valeurs("id")).isEqualTo(avant.subList(0, 2));
        assertThat(page2.valeurs("id")).as("un décalage OFFSET aurait rendu de nouveau le 2e élément").isEqualTo(avant.subList(2, 4));
    }

    @Test
    @DisplayName("refus : taille hors bornes, curseur illisible ou forgé (date que PostgreSQL ne compare pas), page au-delà de 0 : "
        + "400 PAGINATION_INVALIDE ; taille non entière : 400 PARAMETRE_INVALIDE ; jamais 500")
    void refus() throws Exception {
        Acteur client = acteur(UserRole.CLIENT);
        UUID conversation = conversation(client, acteur(UserRole.PRESTATAIRE), horodatage());
        notification(client, horodatage());
        String historique = "/api/v1/chat/conversations/" + conversation + "/messages";
        String forge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            ("1|+294277-01-01T00:00:00|" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
        String horsDeLaBase = Base64.getUrlEncoder().withoutPadding().encodeToString(
            ("1|9999-12-31T23:59:59.999999|ffffffff-ffff-ffff-ffff-ffffffffffff").getBytes(StandardCharsets.UTF_8));

        refuser(client, get("/api/v1/notifications").param("taille", "0"), "PAGINATION_INVALIDE");
        refuser(client, get("/api/v1/notifications").param("taille", "101"), "PAGINATION_INVALIDE");
        refuser(client, get("/api/v1/notifications").param("curseur", "%%%"), "PAGINATION_INVALIDE");
        refuser(client, get("/api/v1/notifications").param("curseur", forge), "PAGINATION_INVALIDE");
        refuser(client, get("/api/v1/notifications").param("taille", "dix"), "PARAMETRE_INVALIDE");
        refuser(client, get(historique).param("page", "1"), "PAGINATION_INVALIDE");
        refuser(client, get(historique).param("page", "-1"), "PAGINATION_INVALIDE");
        refuser(client, get(historique).param("size", "1000"), "PAGINATION_INVALIDE");
        Page auDela = lire(client, get("/api/v1/notifications").param("curseur", horsDeLaBase));
        assertThat(auDela.valeurs("id")).as("curseur valide à la date maximale (31/12/9999) : toute la liste suit, sans erreur")
            .isEqualTo(ids("SELECT id FROM notifications WHERE user_id = ?", client.id()));
    }

    @Test
    @DisplayName("un curseur ne donne accès à rien d'autre : celui d'une liste d'autrui, rejoué sur la sienne, ne lit que la sienne")
    void curseurSansPrivilege() throws Exception {
        Acteur awa = acteur(UserRole.CLIENT);
        Acteur moussa = acteur(UserRole.CLIENT);
        for (int i = 0; i < 3; i++) {
            notification(awa, horodatage());
            notification(moussa, horodatage());
        }

        Page pageDAwa = lire(awa, get("/api/v1/notifications").param("taille", "1"));
        Page rejoueeParMoussa = lire(moussa, get("/api/v1/notifications").param("curseur", pageDAwa.curseur()));

        assertThat(rejoueeParMoussa.valeurs("id")).isNotEmpty()
            .isSubsetOf(ids("SELECT id FROM notifications WHERE user_id = ?", moussa.id()));
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private void exigerParcours(Acteur acteur, String url, String champ, List<String> oracle) throws Exception {
        exigerParcours(acteur, url, champ, oracle, 2);
    }

    /**
     * La liste lue page après page (pages de {@code taille}) rend exactement {@code oracle} ; chaque page coûte autant
     * d'instructions SQL que la première ; la dernière n'a pas d'en-tête ; sans paramètre, la première page de 50.
     */
    private void exigerParcours(Acteur acteur, String url, String champ, List<String> oracle, int taille) throws Exception {
        List<Page> pages = parcourir(acteur, url, taille);
        List<String> lus = pages.stream().flatMap(page -> page.valeurs(champ).stream()).toList();
        Page sansParametre = lire(acteur, get(url));

        System.out.printf("[mesure #32] %-40s %d éléments, %d pages de %d, instructions par page : %s%n",
            url.replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", "{id}"), lus.size(), pages.size(), taille,
            pages.stream().map(Page::instructions).distinct().toList());
        assertThat(lus).as("%s : ordre SQL, sans doublon ni oubli", url).isEqualTo(oracle);
        assertThat(pages).extracting(Page::instructions).as("%s : la page suivante coûte autant que la première", url)
            .containsOnly(pages.get(0).instructions());
        assertThat(sansParametre.valeurs(champ)).as("%s sans paramètre : les 50 premiers", url)
            .isEqualTo(oracle.subList(0, Math.min(50, oracle.size())));
        assertThat(sansParametre.curseur() != null).as("%s sans paramètre : curseur si et seulement s'il en reste", url)
            .isEqualTo(oracle.size() > 50);
    }

    private List<Page> parcourir(Acteur acteur, String url, int taille) throws Exception {
        List<Page> pages = new ArrayList<>();
        String curseur = null;
        for (int garde = 0; garde < 1_000; garde++) {
            MockHttpServletRequestBuilder requete = get(url).param("taille", String.valueOf(taille));
            if (curseur != null) {
                requete.param("curseur", curseur);
            }
            Page page = lire(acteur, requete);
            pages.add(page);
            assertThat(page.corps().size() > 0 || page.curseur() == null).as("une page vide n'annonce pas de suite").isTrue();
            curseur = page.curseur();
            if (curseur == null) {
                return pages;
            }
        }
        throw new AssertionError("plus de 1 000 pages : les curseurs ne progressent pas");
    }

    private Page lire(Acteur acteur, MockHttpServletRequestBuilder requete) throws Exception {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        MockHttpServletResponse reponse = mvc.perform(requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()))
            .andReturn().getResponse();
        long instructions = statistiques.getPrepareStatementCount();
        String corps = reponse.getContentAsString(StandardCharsets.UTF_8);
        assertThat(reponse.getStatus()).as("corps : %s", corps).isEqualTo(200);
        JsonNode liste = json.readTree(corps);
        assertThat(liste.isArray()).as("le corps reste un tableau JSON").isTrue();
        return new Page(liste, reponse.getHeader(ENTETE), instructions);
    }

    private void refuser(Acteur acteur, MockHttpServletRequestBuilder requete, String code) throws Exception {
        MockHttpServletResponse reponse = mvc.perform(requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()))
            .andReturn().getResponse();
        String corps = reponse.getContentAsString(StandardCharsets.UTF_8);
        assertThat(reponse.getStatus()).as("corps : %s", corps).isEqualTo(400);
        assertThat(json.readTree(corps).get("code").asText()).isEqualTo(code);
    }

    private List<String> ids(String sql, Object... parametres) {
        return jdbc.queryForList(sql, UUID.class, parametres).stream().map(UUID::toString).toList();
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, true)",
            id, role.name() + " " + id.toString().substring(0, 8), email, "!aucune-connexion", role.name());
        return new Acteur(id, jetons.generateToken(User.builder().id(id).email(email).role(role).build()));
    }

    private UUID demande(Acteur client, Acteur prestataire, LocalDateTime creee) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Demande paginée', 'EN_COURS', ?, ?)""",
            id, client.id(), prestataire.id(), Timestamp.valueOf(creee), Timestamp.valueOf(creee));
        return id;
    }

    private UUID conversation(Acteur client, Acteur prestataire, LocalDateTime creee) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO conversations (id, client_id, prestataire_id, created_at) VALUES (?, ?, ?, ?)",
            id, client.id(), prestataire.id(), Timestamp.valueOf(creee));
        return id;
    }

    private void message(UUID conversation, Acteur auteur, LocalDateTime envoye) {
        jdbc.update("INSERT INTO messages (id, conversation_id, auteur_id, type, contenu, created_at) VALUES (?, ?, ?, 'TEXT', ?, ?)",
            UUID.randomUUID(), conversation, auteur.id(), "Bonjour", Timestamp.valueOf(envoye));
    }

    private void notification(Acteur destinataire, LocalDateTime creee) {
        jdbc.update("INSERT INTO notifications (id, user_id, titre, message, created_at) VALUES (?, ?, ?, ?, ?)",
            UUID.randomUUID(), destinataire.id(), "Avis", "Notification paginée", Timestamp.valueOf(creee));
    }

    private void devis(UUID demande, Acteur prestataire, LocalDateTime propose, String statut) {
        boolean clos = !"PROPOSE".equals(statut);
        jdbc.update("""
            INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, cloture_le)
            VALUES (?, ?, ?, 15000, 'Devis paginé', ?, ?, ?, ?)""",
            UUID.randomUUID(), demande, prestataire.id(), statut, Timestamp.valueOf(propose),
            Timestamp.valueOf(propose.plusDays(7)), clos ? Timestamp.valueOf(propose.plusHours(1)) : null);
    }

    private void dossierKyc(Acteur prestataire, LocalDateTime soumis) {
        jdbc.update("""
            INSERT INTO kyc_dossiers (prestataire_id, statut, cle_document, type_document, soumis_le)
            VALUES (?, 'PENDING', ?, 'PDF', ?)""", prestataire.id(), UUID.randomUUID().toString(), Timestamp.valueOf(soumis));
    }

    private void litigeEnMediation(LocalDateTime ouvert) {
        Acteur client = acteur(UserRole.CLIENT);
        UUID demande = demande(client, acteur(UserRole.PRESTATAIRE), ouvert.minusDays(1));
        jdbc.update("""
            INSERT INTO disputes (id, demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                  mediation_le, mediation_demandee_par)
            VALUES (?, ?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', ?, 'MEDIATION', ?, ?, 'AUTEUR')""",
            UUID.randomUUID(), demande, client.id(), "Litige de pagination", Timestamp.valueOf(ouvert),
            Timestamp.valueOf(ouvert.plusHours(1)));
    }

    /** Dates toutes distinctes et croissantes, à la microseconde. */
    private LocalDateTime horodatage() {
        return ORIGINE.plusMinutes(minutes.incrementAndGet());
    }

    private record Acteur(UUID id, String jeton) {
    }

    private record Page(JsonNode corps, String curseur, long instructions) {
        List<String> valeurs(String champ) {
            List<String> valeurs = new ArrayList<>();
            corps.forEach(element -> valeurs.add(element.get(champ).asText()));
            return valeurs;
        }
    }
}

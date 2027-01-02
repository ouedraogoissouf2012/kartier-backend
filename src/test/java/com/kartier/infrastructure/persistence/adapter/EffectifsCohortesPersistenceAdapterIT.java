package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.infrastructure.persistence.repository.CohortesJpaRepository;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Relevé des cohortes (#17) sur PostgreSQL réel, migrations Flyway jouées (V24 comprise) :
 * <ul>
 *   <li>la vue {@code activites_utilisateurs} : chaque action comptée, avec son auteur et sa date exacts, et rien d'autre
 *       (l'autre partie, une décision d'administrateur, une clôture automatique ne comptent pas) ;</li>
 *   <li>les inscrits : clients et prestataires de [début, fin[, comptes désactivés compris, administrateurs exclus,
 *       regroupés par mois civil et par rôle ;</li>
 *   <li>les fenêtres des jalons, à la microseconde près, calculées à partir de {@link JalonRetention} : la requête et le
 *       domaine ne peuvent pas diverger ;</li>
 *   <li>le plan d'exécution : les bornes de dates constantes sont poussées dans chaque branche de la vue.</li>
 * </ul>
 *
 * <p>La base est partagée par tous les {@code *IT} et rien n'y est effacé. Les inscrits des autres tests le sont à l'heure
 * réelle ; ceux de ce test le sont dans une année qui lui est propre (1990, puis deux ans d'écart d'un test à l'autre) : les
 * inscrits d'un autre test n'entrent jamais dans ses comptes. Les interactions n'y entrent que par leurs auteurs.
 *
 * <p>Cette année est <b>révolue</b>, et non à venir (elle valait 2090 jusqu'au #38). Un inscrit daté du futur reste en tête
 * de toute liste triée par date d'inscription décroissante : ceux-ci occupaient donc les premières pages que
 * {@code RequetesParListeParcoursIT.utilisateursAdmin} mesure, et ce parcours échouait dès que l'ordre d'exécution — celui
 * du système de fichiers, qu'un simple fichier ajouté suffit à changer — plaçait ce test-ci avant lui. Une année révolue les
 * place en queue, où ils ne gênent personne. Ce test ne compare qu'à ses propres bornes, jamais à l'heure réelle : le sens
 * de l'écart ne lui change rien.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(EffectifsCohortesPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EffectifsCohortesPersistenceAdapterIT extends AvecPostgresReel {

    private static final AtomicInteger ESSAIS = new AtomicInteger();
    private static final Duration MICRO = Duration.ofNanos(1_000);

    /** Première année de l'ère propre à ce test, révolue pour les raisons dites plus haut (#38). */
    private static final int PREMIERE_ANNEE = 1990;

    @Autowired
    private EffectifsCohortesPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    private int annee;
    /** Prestataire hors de toute plage de ce test (inscrit à l'heure réelle), partenaire des demandes des clients. */
    private UUID partenaire;

    @BeforeEach
    void anneeVierge() {
        annee = PREMIERE_ANNEE + 2 * ESSAIS.getAndIncrement();
        partenaire = utilisateur(UserRole.PRESTATAIRE, true, null);
    }

    @Test
    @DisplayName("vue des interactions : chaque action, avec son auteur et sa date exacts ; ni l'autre partie, ni l'administrateur, "
        + "ni les clôtures automatiques")
    void interactions() {
        LocalDateTime j = mois(3).atDay(15).atTime(10, 0, 0, 123_456_000);
        UUID client = utilisateur(UserRole.CLIENT, true, j);
        UUID prestataire = utilisateur(UserRole.PRESTATAIRE, true, j);
        UUID admin = utilisateur(UserRole.ADMIN, true, j);
        List<Interaction> attendues = new ArrayList<>();

        // D1 : demande, messages texte et vocal, devis remplacé puis accepté, séquestre payé puis libéré par le client.
        UUID d1 = demande(client, prestataire, "TERMINEE", j.plusDays(1));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(1)));
        UUID conversation = conversation(d1, client, prestataire, j.plusDays(1));
        messageTexte(conversation, client, j.plusDays(2));
        attendues.add(new Interaction(client, "MESSAGE_ENVOYE", j.plusDays(2)));
        messageVocal(conversation, prestataire, j.plusDays(3));
        attendues.add(new Interaction(prestataire, "MESSAGE_ENVOYE", j.plusDays(3)));
        devis(d1, prestataire, "REMPLACE", j.plusDays(4), j.plusDays(5));
        attendues.add(new Interaction(prestataire, "DEVIS_PROPOSE", j.plusDays(4)));
        UUID dv2 = devis(d1, prestataire, "ACCEPTE", j.plusDays(5), j.plusDays(6));
        attendues.add(new Interaction(prestataire, "DEVIS_PROPOSE", j.plusDays(5)));
        attendues.add(new Interaction(client, "DEVIS_REPONDU", j.plusDays(6)));
        sequestreRegle(d1, dv2, client, prestataire, j.plusDays(7), "CONFIRMATION_CLIENT", j.plusDays(8));
        attendues.add(new Interaction(client, "PAIEMENT", j.plusDays(7)));
        attendues.add(new Interaction(client, "PRESTATION_CONFIRMEE", j.plusDays(8)));

        // D2 : devis refusé ; litige ouvert par le prestataire puis retiré.
        UUID d2 = demande(client, prestataire, "TERMINEE", j.plusDays(9));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(9)));
        devis(d2, prestataire, "REFUSE", j.plusDays(10), j.plusDays(11));
        attendues.add(new Interaction(prestataire, "DEVIS_PROPOSE", j.plusDays(10)));
        attendues.add(new Interaction(client, "DEVIS_REPONDU", j.plusDays(11)));
        litige(d2, prestataire, "PRESTATAIRE", "CLOSED", j.plusDays(12), null, null, null, null, j.plusDays(13), null);
        attendues.add(new Interaction(prestataire, "LITIGE_OUVERT", j.plusDays(12)));
        attendues.add(new Interaction(prestataire, "LITIGE_RETIRE", j.plusDays(13)));

        // D3 : devis en attente (le client n'a rien fait) ; litige du client, médiation demandée par le prestataire
        // (défendeur), arbitrage par le client (auteur), tranché par un administrateur (aucune interaction).
        UUID d3 = demande(client, prestataire, "TERMINEE", j.plusDays(14));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(14)));
        devis(d3, prestataire, "PROPOSE", j.plusDays(15), null);
        attendues.add(new Interaction(prestataire, "DEVIS_PROPOSE", j.plusDays(15)));
        litige(d3, client, "CLIENT", "RESOLVED", j.plusDays(16), j.plusDays(17), "DEFENDEUR", j.plusDays(18), "AUTEUR",
            j.plusDays(19), admin);
        attendues.add(new Interaction(client, "LITIGE_OUVERT", j.plusDays(16)));
        attendues.add(new Interaction(prestataire, "LITIGE_ESCALADE", j.plusDays(17)));
        attendues.add(new Interaction(client, "LITIGE_ESCALADE", j.plusDays(18)));

        // D4 : litige du prestataire, médiation puis arbitrage demandés par le client (défendeur).
        UUID d4 = demande(client, prestataire, "TERMINEE", j.plusDays(20));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(20)));
        litige(d4, prestataire, "PRESTATAIRE", "ARBITRATION", j.plusDays(21), j.plusDays(21).plusHours(6), "DEFENDEUR",
            j.plusDays(21).plusHours(12), "DEFENDEUR", null, null);
        attendues.add(new Interaction(prestataire, "LITIGE_OUVERT", j.plusDays(21)));
        attendues.add(new Interaction(client, "LITIGE_ESCALADE", j.plusDays(21).plusHours(6)));
        attendues.add(new Interaction(client, "LITIGE_ESCALADE", j.plusDays(21).plusHours(12)));

        // D5 : litige du client, médiation par le client (auteur), arbitrage par le prestataire (défendeur).
        UUID d5 = demande(client, prestataire, "TERMINEE", j.plusDays(22));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(22)));
        litige(d5, client, "CLIENT", "ARBITRATION", j.plusDays(23), j.plusDays(23).plusHours(6), "AUTEUR",
            j.plusDays(23).plusHours(12), "DEFENDEUR", null, null);
        attendues.add(new Interaction(client, "LITIGE_OUVERT", j.plusDays(23)));
        attendues.add(new Interaction(client, "LITIGE_ESCALADE", j.plusDays(23).plusHours(6)));
        attendues.add(new Interaction(prestataire, "LITIGE_ESCALADE", j.plusDays(23).plusHours(12)));

        // D6 : devis accepté, séquestre payé puis libéré automatiquement (la libération n'est pas une action du client).
        UUID d6 = demande(client, prestataire, "TERMINEE", j.plusDays(24));
        attendues.add(new Interaction(client, "DEMANDE_CREEE", j.plusDays(24)));
        UUID dv5 = devis(d6, prestataire, "ACCEPTE", j.plusDays(24).plusHours(6), j.plusDays(24).plusHours(12));
        attendues.add(new Interaction(prestataire, "DEVIS_PROPOSE", j.plusDays(24).plusHours(6)));
        attendues.add(new Interaction(client, "DEVIS_REPONDU", j.plusDays(24).plusHours(12)));
        sequestreRegle(d6, dv5, client, prestataire, j.plusDays(25), "LIBERATION_AUTOMATIQUE", j.plusDays(26));
        attendues.add(new Interaction(client, "PAIEMENT", j.plusDays(25)));

        // Note du client (l'évalué n'agit pas), offre de service et pièce d'identité du prestataire.
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, created_at, revealed_at) "
            + "VALUES (?, ?, ?, 5, ?, ?)", d1, client, prestataire, ts(j.plusDays(27)), ts(j.plusDays(27)));
        attendues.add(new Interaction(client, "EVALUATION_DONNEE", j.plusDays(27)));
        jdbc.update("INSERT INTO services_offerts (prestataire_id, categorie, titre, created_at) VALUES (?, 'PLOMBERIE', 'Plomberie', ?)",
            prestataire, ts(j.plusDays(28)));
        attendues.add(new Interaction(prestataire, "SERVICE_PUBLIE", j.plusDays(28)));
        jdbc.update("INSERT INTO kyc_dossiers (prestataire_id, statut, cle_document, type_document, soumis_le) "
            + "VALUES (?, 'PENDING', ?, 'PDF', ?)", prestataire, UUID.randomUUID().toString(), ts(j.plusDays(29)));
        attendues.add(new Interaction(prestataire, "KYC_SOUMIS", j.plusDays(29)));

        // Ne comptent pas : notification reçue, position de suivi, évaluation archivée par V14.
        // lue et lue_le vont ensemble depuis V29 (#39).
        jdbc.update("INSERT INTO notifications (user_id, titre, message, lue, lue_le, created_at) "
                + "VALUES (?, 'Titre', 'Message', TRUE, ?, ?)",
            client, ts(j.plusDays(2)), ts(j.plusDays(2)));
        jdbc.update("INSERT INTO positions_suivi (demande_id, latitude, longitude, recue_le) VALUES (?, 5.3, -4.0, ?)",
            d4, ts(j.plusDays(20)));
        jdbc.update("INSERT INTO evaluations_archivees (id, demande_id, evaluateur_id, evalue_id, note, created_at, motif) "
            + "VALUES (?, ?, ?, ?, 1, ?, 'SANS_DEMANDE')", UUID.randomUUID(), null, client, prestataire, ts(j.plusDays(3)));

        assertThat(interactionsDe(client)).containsExactlyElementsOf(triees(attendues, client));
        assertThat(interactionsDe(prestataire)).containsExactlyElementsOf(triees(attendues, prestataire));
        assertThat(interactionsDe(admin)).isEmpty();
        assertThat(interactionsDe(partenaire)).isEmpty();

        // Toutes dans les 30 premiers jours : actifs à J30 seulement ; l'administrateur n'est dans aucune cohorte.
        assertThat(adapter.loadInscritsEntre(mois(3).atDay(1).atStartOfDay(), mois(4).atDay(1).atStartOfDay()))
            .containsExactlyInAnyOrder(
                new EffectifsCohorte(mois(3), UserRole.CLIENT, 1, actifs(1, 0, 0)),
                new EffectifsCohorte(mois(3), UserRole.PRESTATAIRE, 1, actifs(1, 0, 0)));
    }

    @Test
    @DisplayName("fenêtres des jalons à la microseconde : [J, J+30[, [J+30, J+60[, [J+60, J+90[ ; rien avant l'inscription ni à J+90")
    void fenetres() {
        List<Duration> decalages = List.of(
            MICRO.negated(),
            Duration.ZERO,
            jours(JalonRetention.J30.finFenetreJours()).minus(MICRO),
            jours(JalonRetention.J60.debutFenetreJours()),
            jours(JalonRetention.J60.finFenetreJours()).minus(MICRO),
            jours(JalonRetention.J90.debutFenetreJours()),
            jours(JalonRetention.J90.finFenetreJours()).minus(MICRO),
            jours(JalonRetention.J90.finFenetreJours()));
        List<Map<JalonRetention, Long>> attendus = List.of(
            actifs(0, 0, 0), actifs(1, 0, 0), actifs(1, 0, 0), actifs(0, 1, 0),
            actifs(0, 1, 0), actifs(0, 0, 1), actifs(0, 0, 1), actifs(0, 0, 0));
        // Un client par mois (de janvier à août), inscrit le 15 à 10:00:00,123456, une seule demande, au décalage donné.
        for (int i = 0; i < decalages.size(); i++) {
            LocalDateTime inscription = mois(i + 1).atDay(15).atTime(10, 0, 0, 123_456_000);
            UUID client = utilisateur(UserRole.CLIENT, true, inscription);
            demande(client, partenaire, "OUVERTE", inscription.plus(decalages.get(i)));
        }

        List<EffectifsCohorte> effectifs = adapter.loadInscritsEntre(mois(1).atDay(1).atStartOfDay(), mois(9).atDay(1).atStartOfDay());

        List<EffectifsCohorte> attendues = new ArrayList<>();
        for (int i = 0; i < decalages.size(); i++) {
            attendues.add(new EffectifsCohorte(mois(i + 1), UserRole.CLIENT, 1, attendus.get(i)));
        }
        assertThat(effectifs).containsExactlyInAnyOrderElementsOf(attendues);
    }

    @Test
    @DisplayName("inscrits de [début, fin[ par mois et par rôle, désactivés compris, administrateurs exclus ; un actif compte une fois")
    void inscrits() {
        // Janvier : trois clients (l'un inscrit à minuit pile le 1er, l'un désactivé), un prestataire, un administrateur.
        UUID actif = utilisateur(UserRole.CLIENT, true, mois(1).atDay(10).atTime(9, 0));
        UUID desactive = utilisateur(UserRole.CLIENT, false, mois(1).atDay(20).atTime(9, 0));
        utilisateur(UserRole.CLIENT, true, mois(1).atDay(1).atStartOfDay());
        UUID prestataire = utilisateur(UserRole.PRESTATAIRE, true, mois(1).atEndOfMonth().atTime(23, 59, 59, 999_999_000));
        UUID admin = utilisateur(UserRole.ADMIN, true, mois(1).atDay(5).atTime(9, 0));
        // L'actif agit souvent : trois demandes et deux messages à J30, une demande à J90 ; il ne compte qu'une fois.
        for (int jour : new int[] {1, 2, 3, 61}) {
            demande(actif, partenaire, "OUVERTE", mois(1).atDay(10).atTime(9, 0).plusDays(jour));
        }
        UUID conversation = conversation(null, actif, partenaire, mois(1).atDay(10).atTime(9, 0));
        messageTexte(conversation, actif, mois(1).atDay(12).atTime(9, 0));
        messageTexte(conversation, actif, mois(1).atDay(13).atTime(9, 0));
        demande(desactive, partenaire, "OUVERTE", mois(1).atDay(25).atTime(9, 0));
        demande(admin, partenaire, "OUVERTE", mois(1).atDay(6).atTime(9, 0));
        jdbc.update("INSERT INTO services_offerts (prestataire_id, categorie, titre, created_at) VALUES (?, 'MENAGE', 'Ménage', ?)",
            prestataire, ts(mois(2).atDay(1).atTime(0, 0).plusDays(40)));
        // Février : un client. Mars : personne. Hors bornes : une microseconde avant le début, et à la fin exacte.
        utilisateur(UserRole.CLIENT, true, mois(2).atDay(28).atTime(12, 0));
        utilisateur(UserRole.CLIENT, true, mois(1).atDay(1).atStartOfDay().minus(MICRO));
        utilisateur(UserRole.CLIENT, true, mois(4).atDay(1).atStartOfDay());

        List<EffectifsCohorte> effectifs = adapter.loadInscritsEntre(mois(1).atDay(1).atStartOfDay(), mois(4).atDay(1).atStartOfDay());

        assertThat(effectifs).containsExactlyInAnyOrder(
            new EffectifsCohorte(mois(1), UserRole.CLIENT, 3, actifs(2, 0, 1)),
            new EffectifsCohorte(mois(1), UserRole.PRESTATAIRE, 1, actifs(0, 1, 0)),
            new EffectifsCohorte(mois(2), UserRole.CLIENT, 1, actifs(0, 0, 0)));
    }

    @Test
    @DisplayName("plan d'exécution : les bornes de dates constantes sont poussées dans chacune des 12 branches de la vue (seules les "
        + "interactions de la période sont lues)")
    void plan() throws Exception {
        LocalDateTime debut = mois(1).atDay(1).atStartOfDay();
        LocalDateTime finDesInteractions = debut.plusYears(1).plusDays(JalonRetention.J90.finFenetreJours());
        String requete = CohortesJpaRepository.class
            .getMethod("releverInscritsEntre", LocalDateTime.class, LocalDateTime.class, Collection.class,
                int.class, int.class, int.class, int.class, int.class, int.class)
            .getAnnotation(Query.class).value()
            // Les noms les plus longs d'abord : « :debutJ30 » avant « :debut ».
            .replace(":debutJ30", "0").replace(":finJ30", "30")
            .replace(":debutJ60", "30").replace(":finJ60", "60")
            .replace(":debutJ90", "60").replace(":finJ90", "90")
            .replace(":debut", "TIMESTAMP '" + Timestamp.valueOf(debut) + "'")
            .replace(":fin", "TIMESTAMP '" + Timestamp.valueOf(debut.plusYears(1)) + "'")
            .replace(":roles", "'CLIENT', 'PRESTATAIRE'");

        List<String> plan = jdbc.query("EXPLAIN " + requete, (ligne, numero) -> ligne.getString(1));

        // La borne de fin (fin de la plage + fin de J90), calculée par PostgreSQL à la préparation, doit figurer dans la
        // condition de lecture de chaque branche : une branche qui ne la recevrait pas lirait toute sa table à chaque calcul.
        String borne = "< '" + finDesInteractions.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "'";
        long branchesBornees = plan.stream().filter(ligne -> ligne.contains(borne)).count();
        assertThat(branchesBornees).as("conditions portant la borne %s", borne).isGreaterThanOrEqualTo(12);
    }

    private YearMonth mois(int numero) {
        return YearMonth.of(annee, numero);
    }

    private static Duration jours(int jours) {
        return Duration.ofDays(jours);
    }

    private static Map<JalonRetention, Long> actifs(long j30, long j60, long j90) {
        return Map.of(JalonRetention.J30, j30, JalonRetention.J60, j60, JalonRetention.J90, j90);
    }

    /** Utilisateur inscrit à {@code inscription}, ou à l'heure réelle de la base si {@code null}. */
    private UUID utilisateur(UserRole role, boolean actif, LocalDateTime inscription) {
        UUID id = UUID.randomUUID();
        if (inscription == null) {
            jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, '!aucune-connexion', ?, ?)",
                id, "Utilisateur " + role, id + "@example.test", role.name(), actif);
        } else {
            jdbc.update("INSERT INTO users (id, nom, email, password, role, actif, created_at, updated_at) "
                    + "VALUES (?, ?, ?, '!aucune-connexion', ?, ?, ?, ?)",
                id, "Utilisateur " + role, id + "@example.test", role.name(), actif, ts(inscription), ts(inscription));
        }
        return id;
    }

    private UUID demande(UUID client, UUID prestataire, String statut, LocalDateTime creeeLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at) "
            + "VALUES (?, ?, ?, 'PLOMBERIE', 'Intervention', ?, ?, ?)", id, client, prestataire, statut, ts(creeeLe), ts(creeeLe));
        return id;
    }

    private UUID conversation(UUID demande, UUID client, UUID prestataire, LocalDateTime creeeLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO conversations (id, demande_id, client_id, prestataire_id, created_at) VALUES (?, ?, ?, ?, ?)",
            id, demande, client, prestataire, ts(creeeLe));
        return id;
    }

    private void messageTexte(UUID conversation, UUID auteur, LocalDateTime envoyeLe) {
        jdbc.update("INSERT INTO messages (conversation_id, auteur_id, contenu, type, created_at) VALUES (?, ?, 'Bonjour', 'TEXT', ?)",
            conversation, auteur, ts(envoyeLe));
    }

    private void messageVocal(UUID conversation, UUID auteur, LocalDateTime envoyeLe) {
        jdbc.update("INSERT INTO messages (conversation_id, auteur_id, type, cle_audio, format_audio, duree_audio_ms, created_at) "
            + "VALUES (?, ?, 'AUDIO', ?, 'M4A', 1500, ?)", conversation, auteur, UUID.randomUUID().toString(), ts(envoyeLe));
    }

    /** Devis proposé à {@code proposeLe}, clos à {@code clotureLe} (absent : en attente). */
    private UUID devis(UUID demande, UUID prestataire, String statut, LocalDateTime proposeLe, LocalDateTime clotureLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, "
                + "cloture_le) VALUES (?, ?, ?, 25000, 'Devis', ?, ?, ?, ?)",
            id, demande, prestataire, statut, ts(proposeLe), ts(proposeLe.plusDays(30)), clotureLe == null ? null : ts(clotureLe));
        return id;
    }

    /** Séquestre payé à {@code encaisseLe}, libéré au prestataire à {@code closLe} pour {@code motif}. */
    private void sequestreRegle(UUID demande, UUID devis, UUID client, UUID prestataire, LocalDateTime encaisseLe, String motif,
                                LocalDateTime closLe) {
        jdbc.update("INSERT INTO transactions (demande_id, devis_id, client_id, prestataire_id, montant_xof, statut, cree_le, "
                + "reference_encaissement, encaisse_le, motif_cloture, clos_le, part_prestataire_xof, part_client_xof, reglement) "
                + "VALUES (?, ?, ?, ?, 25000, 'RELEASED', ?, ?, ?, ?, ?, 25000, 0, 'A_TRANSMETTRE')",
            demande, devis, client, prestataire, ts(encaisseLe.minusHours(1)), "REF-" + UUID.randomUUID(), ts(encaisseLe), motif,
            ts(closLe));
    }

    private void litige(UUID demande, UUID auteur, String roleAuteur, String statut, LocalDateTime ouvertLe,
                        LocalDateTime mediationLe, String mediationPar, LocalDateTime arbitrageLe, String arbitragePar,
                        LocalDateTime closLe, UUID decidePar) {
        boolean tranche = "RESOLVED".equals(statut);
        jdbc.update("INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, mediation_le, "
                + "mediation_demandee_par, arbitrage_le, arbitrage_demande_par, clos_le, en_faveur_de, part_prestataire_pourcent, "
                + "motivation, decide_par) VALUES (?, ?, ?, 'AUTRE', 'Litige de test', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            demande, auteur, roleAuteur, statut, ts(ouvertLe), ts(mediationLe), mediationPar, ts(arbitrageLe), arbitragePar,
            ts(closLe), tranche ? "CLIENT" : null, tranche ? 0 : null, tranche ? "Décision de test" : null, decidePar);
    }

    private List<Interaction> interactionsDe(UUID utilisateur) {
        return jdbc.query("SELECT utilisateur_id, nature, le FROM activites_utilisateurs WHERE utilisateur_id = ? ORDER BY le, nature",
            (ligne, numero) -> new Interaction(ligne.getObject("utilisateur_id", UUID.class), ligne.getString("nature"),
                ligne.getTimestamp("le").toLocalDateTime()),
            utilisateur);
    }

    private static List<Interaction> triees(List<Interaction> interactions, UUID utilisateur) {
        return interactions.stream()
            .filter(interaction -> interaction.utilisateur().equals(utilisateur))
            .sorted(java.util.Comparator.comparing(Interaction::le).thenComparing(Interaction::nature))
            .toList();
    }

    private static Timestamp ts(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }

    private record Interaction(UUID utilisateur, String nature, LocalDateTime le) {
    }
}

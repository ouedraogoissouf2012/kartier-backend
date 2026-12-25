package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapperImpl;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Évaluations sur PostgreSQL réel, migrations Flyway jouées (V14 comprise). Ce qu'un substitut ne peut pas prouver :
 * que les requêtes du profil et du Trust Score écartent vraiment les notes non révélées (bornes comprises), que la
 * base garantit « une note par participant et par demande » même sous concurrence, que seule cette violation devient
 * un conflit, que le verrou de la demande bloque réellement une seconde transaction, et le sort des évaluations quand
 * on supprime leur demande ou un compte.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({EvaluationPersistenceAdapter.class, ProfilePersistenceAdapter.class, StatistiquesEvaluationsPersistenceAdapter.class,
    DemandePersistenceAdapter.class, UserPersistenceMapperImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EvaluationPersistenceAdapterIT extends AvecPostgresReel {

    /** Instant de lecture ; la partie fractionnaire vérifie l'aller-retour à la microseconde. */
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 21, 8, 0, 0, 123_456_000);

    @Autowired
    private EvaluationPersistenceAdapter evaluations;

    @Autowired
    private ProfilePersistenceAdapter profils;

    @Autowired
    private StatistiquesEvaluationsPersistenceAdapter statistiques;

    @Autowired
    private DemandePersistenceAdapter demandes;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID prestataire;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        prestataire = utilisateur("PRESTATAIRE");
    }

    @Test
    @DisplayName("enregistrer puis relire : identifiant attribué, chaque champ relu à l'identique, dates à la microseconde")
    void enregistrerPuisRelire() {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);

        Evaluation enregistree = dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 4, T.plusDays(2))));

        assertThat(enregistree.getId()).isNotNull();
        assertThat(evaluations.findByDemandeId(demande)).singleElement()
            .usingRecursiveComparison().isEqualTo(enregistree);
        assertThat(enregistree.getRevealedAt()).isEqualTo(T.plusDays(2));
        assertThat(enregistree.getCreatedAt()).isEqualTo(T.minusHours(1));
    }

    @Test
    @DisplayName("profil et Trust Score : seules les notes reçues et révélées à l'instant de lecture comptent, bornes comprises")
    void seulesLesNotesRevelees() {
        noteRecue(5, T);
        noteRecue(3, T.minusDays(1));
        noteRecue(1, T.plusNanos(1_000));
        noteRecue(1, T.plusHours(72));
        UUID autrePrestataire = utilisateur("PRESTATAIRE");
        UUID client = utilisateur("CLIENT");
        dansUneTransaction(() -> evaluations.enregistrer(note(demandeTerminee(client, autrePrestataire), client, autrePrestataire, 2, T.minusDays(3))));

        assertThat(profils.findEvaluationsReveleesByEvalue(prestataire, T)).extracting(Evaluation::getNote).containsExactlyInAnyOrder(5, 3);
        assertThat(profils.findNoteMoyenneRevelee(prestataire, T)).isEqualTo(4.0);
        assertThat(profils.countEvaluationsRevelees(prestataire, T)).isEqualTo(2);
        assertThat(statistiques.loadReveleesRecuesPar(prestataire, T)).isEqualTo(new StatistiquesEvaluations(2, 8));

        LocalDateTime justeAvant = T.minusNanos(1_000);
        assertThat(profils.findEvaluationsReveleesByEvalue(prestataire, justeAvant)).extracting(Evaluation::getNote).containsExactly(3);
        assertThat(profils.findNoteMoyenneRevelee(prestataire, justeAvant)).isEqualTo(3.0);
        assertThat(profils.countEvaluationsRevelees(prestataire, justeAvant)).isEqualTo(1);
        assertThat(statistiques.loadReveleesRecuesPar(prestataire, justeAvant)).isEqualTo(new StatistiquesEvaluations(1, 3));

        LocalDateTime longtempsApres = T.plusDays(30);
        assertThat(profils.countEvaluationsRevelees(prestataire, longtempsApres)).isEqualTo(4);
        assertThat(statistiques.loadReveleesRecuesPar(prestataire, longtempsApres)).isEqualTo(new StatistiquesEvaluations(4, 10));
    }

    @Test
    @DisplayName("aucune note révélée : profil sans moyenne, compteurs à zéro, cumul 0 et 0")
    void aucuneNoteRevelee() {
        noteRecue(5, T.plusSeconds(1));

        assertThat(profils.findEvaluationsReveleesByEvalue(prestataire, T)).isEmpty();
        assertThat(profils.findNoteMoyenneRevelee(prestataire, T)).isNull();
        assertThat(profils.countEvaluationsRevelees(prestataire, T)).isZero();
        assertThat(statistiques.loadReveleesRecuesPar(prestataire, T)).isEqualTo(new StatistiquesEvaluations(0, 0));
    }

    @Test
    @DisplayName("profil : notes triées de la plus récente à la plus ancienne, avec le nom de l'évaluateur")
    void triEtNom() {
        UUID ancien = utilisateur("CLIENT");
        UUID recent = utilisateur("CLIENT");
        dansUneTransaction(() -> evaluations.enregistrer(note(demandeTerminee(ancien, prestataire), ancien, prestataire, 2, T.minusDays(1))
            .toBuilder().createdAt(T.minusDays(5)).build()));
        dansUneTransaction(() -> evaluations.enregistrer(note(demandeTerminee(recent, prestataire), recent, prestataire, 5, T.minusDays(1))
            .toBuilder().createdAt(T.minusDays(2)).build()));

        assertThat(profils.findEvaluationsReveleesByEvalue(prestataire, T))
            .extracting(Evaluation::getNote, Evaluation::getEvaluateurNom)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(5, "Utilisateur CLIENT"),
                org.assertj.core.groups.Tuple.tuple(2, "Utilisateur CLIENT"));
    }

    @Test
    @DisplayName("une note par participant et par demande : la seconde est refusée (409), la base n'en garde qu'une")
    void uneNoteParParticipant() {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);
        dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 4, T)));

        assertThatThrownBy(() -> dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 1, T))))
            .isInstanceOfSatisfying(ConflitEvaluationException.class, e -> assertThat(e.getMotif()).isEqualTo(Motif.DEJA_SOUMISE));
        assertThat(nombreDEvaluations(demande)).isEqualTo(1);
    }

    @Test
    @DisplayName("concurrence réelle : une seconde note du même participant, bloquée par la première en cours, échoue en conflit (409)")
    void doublonConcurrent() throws Exception {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);

        Throwable echecDeLaSeconde = deuxTransactionsConcurrentes(
            () -> evaluations.enregistrer(note(demande, client, prestataire, 4, T)),
            () -> evaluations.enregistrer(note(demande, client, prestataire, 1, T)));

        assertThat(echecDeLaSeconde).isInstanceOfSatisfying(ConflitEvaluationException.class,
            e -> assertThat(e.getMotif()).isEqualTo(Motif.DEJA_SOUMISE));
        assertThat(nombreDEvaluations(demande)).isEqualTo(1);
    }

    @Test
    @DisplayName("seule l'unicité devient un conflit : note hors bornes, note sur soi-même, demande inconnue restent des erreurs franches")
    void autresContraintesNonTraduites() {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);

        assertThatThrownBy(() -> dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 6, T))))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, client, 4, T))))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> evaluations.enregistrer(note(UUID.randomUUID(), client, prestataire, 4, T))))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 4, T).toBuilder().demandeId(null).build())))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDEvaluations(demande)).isZero();
    }

    @Test
    @DisplayName("reveler : seule l'évaluation visée change de date de révélation ; une évaluation absente est une erreur")
    void reveler() {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);
        Evaluation duClient = dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 4, T.plusDays(2))));
        Evaluation duPrestataire = dansUneTransaction(() -> evaluations.enregistrer(note(demande, prestataire, client, 3, T.plusDays(2))));

        dansUneTransaction(() -> {
            evaluations.reveler(duClient.getId(), T);
            return null;
        });

        assertThat(evaluations.findByDemandeId(demande))
            .extracting(Evaluation::getId, Evaluation::getRevealedAt)
            .containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple(duClient.getId(), T),
                org.assertj.core.groups.Tuple.tuple(duPrestataire.getId(), T.plusDays(2)));
        assertThatThrownBy(() -> dansUneTransaction(() -> {
            evaluations.reveler(UUID.randomUUID(), T);
            return null;
        })).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("verrou réel : une seconde transaction qui verrouille la même demande attend la fin de la première, puis la lit")
    void verrouDeLaDemande() throws Exception {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);

        Throwable echecDeLaSeconde = deuxTransactionsConcurrentes(
            () -> demandes.chargerEtVerrouiller(demande).orElseThrow(),
            () -> demandes.chargerEtVerrouiller(demande).orElseThrow());

        assertThat(echecDeLaSeconde).isNull();
    }

    @Test
    @DisplayName("une demande qui porte des évaluations ne se supprime pas ; la suppression d'un compte emporte ses évaluations")
    void suppressions() {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);
        dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, 2, T)));
        dansUneTransaction(() -> evaluations.enregistrer(note(demande, prestataire, client, 5, T)));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM demandes WHERE id = ?", demande))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDEvaluations(demande)).isEqualTo(2);

        jdbc.update("DELETE FROM users WHERE id = ?", client);

        assertThat(nombreDEvaluations(demande)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demandes WHERE id = ?", Integer.class, demande)).isZero();
    }

    @Test
    @DisplayName("vue stats_prestataires (V6, redéfinie par V14) : seules les notes révélées à l'heure de la base comptent")
    void vueStatistiques() {
        UUID client = utilisateur("CLIENT");
        UUID autreClient = utilisateur("CLIENT");
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, revealed_at) "
            + "VALUES (?, ?, ?, 4, LOCALTIMESTAMP - INTERVAL '1 day')", demandeTerminee(client, prestataire), client, prestataire);
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, revealed_at) "
            + "VALUES (?, ?, ?, 1, LOCALTIMESTAMP + INTERVAL '1 day')", demandeTerminee(autreClient, prestataire), autreClient, prestataire);

        assertThat(jdbc.queryForMap("SELECT nb_evaluations, note_moyenne FROM stats_prestataires WHERE user_id = ?", prestataire))
            .containsEntry("nb_evaluations", 1L)
            .hasEntrySatisfying("note_moyenne", moyenne -> assertThat(new java.math.BigDecimal(moyenne.toString())).isEqualByComparingTo("4.0"));
    }

    /** Une note reçue par {@code prestataire}, d'un nouveau client, sur une nouvelle demande terminée. */
    private void noteRecue(int valeur, LocalDateTime revelation) {
        UUID client = utilisateur("CLIENT");
        UUID demande = demandeTerminee(client, prestataire);
        dansUneTransaction(() -> evaluations.enregistrer(note(demande, client, prestataire, valeur, revelation)));
    }

    private static Evaluation note(UUID demande, UUID evaluateur, UUID evalue, int valeur, LocalDateTime revelation) {
        return Evaluation.builder()
            .demandeId(demande)
            .evaluateurId(evaluateur)
            .evalueId(evalue)
            .note(valeur)
            .commentaire("note " + valeur)
            .createdAt(T.minusHours(1))
            .revealedAt(revelation)
            .build();
    }

    private <R> R dansUneTransaction(Supplier<R> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    /**
     * Joue {@code premiere} dans une transaction laissée ouverte, lance {@code seconde} dans une autre, attend que
     * PostgreSQL la montre <b>bloquée sur un verrou</b>, puis valide la première. Sans ce blocage constaté, le test ne
     * prouverait que le cas séquentiel.
     *
     * @return l'exception levée par la seconde transaction, ou {@code null} si elle a réussi
     */
    private Throwable deuxTransactionsConcurrentes(Supplier<Object> premiere, Supplier<Object> seconde) throws Exception {
        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch validerLaPremiere = new CountDownLatch(1);
        ExecutorService fils = Executors.newFixedThreadPool(2);
        try {
            Future<Object> enCours = fils.submit(() -> transaction.execute(statut -> {
                Object resultat = premiere.get();
                premiereEcrite.countDown();
                attendre(validerLaPremiere);
                return resultat;
            }));
            assertThat(premiereEcrite.await(30, SECONDS)).as("première écriture effectuée").isTrue();
            Future<Object> bloquee = fils.submit(() -> transaction.execute(statut -> seconde.get()));
            attendreUneTransactionBloqueeSurUnVerrou();
            validerLaPremiere.countDown();
            enCours.get(30, SECONDS);
            try {
                bloquee.get(30, SECONDS);
                return null;
            } catch (ExecutionException echec) {
                return echec.getCause();
            }
        } finally {
            validerLaPremiere.countDown();
            fils.shutdownNow();
        }
    }

    private void attendreUneTransactionBloqueeSurUnVerrou() throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(30);
        while (System.nanoTime() < limite) {
            Integer bloquees = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (bloquees != null && bloquees > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("la seconde transaction n'a jamais attendu de verrou : le test ne prouverait rien");
    }

    private static void attendre(CountDownLatch signal) {
        try {
            if (!signal.await(30, SECONDS)) {
                throw new IllegalStateException("signal non reçu dans le délai");
            }
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruption);
        }
    }

    private int nombreDEvaluations(UUID demande) {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM evaluations WHERE demande_id = ?", Integer.class, demande);
        return nombre == null ? 0 : nombre;
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private UUID demandeTerminee(UUID client, UUID prestataireId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, client, prestataireId, "PLOMBERIE", "Fuite sous l'évier", "TERMINEE", T.minusDays(1));
        return id;
    }
}

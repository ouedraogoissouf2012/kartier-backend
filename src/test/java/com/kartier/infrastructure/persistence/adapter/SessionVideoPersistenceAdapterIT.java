package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.AfterEach;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code SessionVideoPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V30 comprise). Ce qu'un faux
 * ne peut pas prouver :
 * <ul>
 *   <li>l'écriture conditionnelle : une lecture périmée n'écrase rien, même quand la seconde transaction est
 *       réellement bloquée sur le verrou de la première ;</li>
 *   <li>l'index unique partiel {@code uq_sessions_video_en_cours} : au plus une session EN_COURS par demande ;</li>
 *   <li>les contraintes de cohérence de V30 (statut ↔ dates, chronologie, participants distincts) ;</li>
 *   <li>l'aller-retour exact des dates à la microseconde ;</li>
 *   <li>l'ordre du journal et le cloisonnement par demande.</li>
 * </ul>
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SessionVideoPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SessionVideoPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 9, 30, 15, 123_456_789);

    @Autowired
    private SessionVideoPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private final List<UUID> comptesCrees = new ArrayList<>();
    private final List<UUID> demandesCreees = new ArrayList<>();
    private UUID client;
    private UUID prestataire;
    private UUID demande;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        demande = demande(client, prestataire);
    }

    /**
     * Le conteneur PostgreSQL d'{@code AvecPostgresReel} est partagé par toutes les classes d'IT, sans remise à zéro
     * entre elles. Chaque test efface donc ce qu'il a créé, dans l'ordre qu'imposent les clés étrangères : les
     * sessions, les demandes, puis les comptes.
     */
    @AfterEach
    void effacerCeQueCeTestACree() {
        for (UUID id : demandesCreees) {
            jdbc.update("DELETE FROM sessions_video WHERE demande_id = ?", id);
        }
        for (UUID id : demandesCreees) {
            jdbc.update("DELETE FROM demandes WHERE id = ?", id);
        }
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM users WHERE id = ?", compte);
        }
        demandesCreees.clear();
        comptesCrees.clear();
    }

    @Test
    @DisplayName("ouverture : identifiant attribué, relue à l'identique, dates à la microseconde")
    void ouverture() {
        SessionVideo proposee = SessionVideo.proposer(demande, client, prestataire, T0);

        SessionVideo enregistree = dansUneTransaction(() -> adapter.ouvrir(proposee));

        assertThat(enregistree.getId()).isNotNull();
        assertThat(enregistree.getProposeeLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findById(enregistree.getId())).get().usingRecursiveComparison().isEqualTo(enregistree);
        assertThat(adapter.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("une session déjà dotée d'un identifiant n'est pas une ouverture")
    void ouvertureAvecIdentifiant() {
        SessionVideo dejaIdentifiee = SessionVideo.proposer(demande, client, prestataire, T0)
            .toBuilder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ouvrir(dejaIdentifiee)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("parcours complet : proposée → en cours → terminée, chaque transition relue avec ses dates")
    void parcoursComplet() {
        SessionVideo proposee = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));

        SessionVideo enCours = dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            proposee.rejoindre(prestataire, T0.plusSeconds(20))));
        SessionVideo terminee = dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.EN_COURS,
            enCours.terminer(client, T0.plusMinutes(9))));

        assertThat(adapter.findById(proposee.getId())).get().usingRecursiveComparison().isEqualTo(terminee);
        assertThat(terminee.duree()).contains(java.time.Duration.ofMinutes(9).minusSeconds(20));
    }

    @Test
    @DisplayName("écriture conditionnelle : une lecture périmée n'écrase rien")
    void lecturePerimee() {
        SessionVideo proposee = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));
        dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            proposee.refuser(prestataire, T0.plusSeconds(10))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            proposee.rejoindre(prestataire, T0.plusSeconds(20)))))
            .isInstanceOf(ConflitSessionVideoException.class);
        assertThat(adapter.findById(proposee.getId())).get()
            .extracting(SessionVideo::getStatut).isEqualTo(StatutSessionVideo.REFUSEE);
    }

    /**
     * Le cas que seul PostgreSQL prouve : la seconde transaction est <b>réellement bloquée</b> sur le verrou de la
     * première, puis réévalue la condition sur la ligne à jour et ne modifie rien. Sans ce blocage constaté, le test
     * ne prouverait que le cas séquentiel.
     */
    @Test
    @DisplayName("deux réponses simultanées : la seconde attend le verrou, puis reçoit un conflit")
    void reponsesSimultanees() throws Exception {
        SessionVideo proposee = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));

        Throwable echec = new TransactionsConcurrentes(transaction, jdbc).jouer(
            () -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
                proposee.rejoindre(prestataire, T0.plusSeconds(20))),
            () -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
                proposee.refuser(prestataire, T0.plusSeconds(21))));

        assertThat(echec).isInstanceOf(ConflitSessionVideoException.class);
        assertThat(adapter.findById(proposee.getId())).get()
            .extracting(SessionVideo::getStatut).isEqualTo(StatutSessionVideo.EN_COURS);
    }

    @Test
    @DisplayName("index unique partiel : une seconde session EN_COURS sur la même demande est refusée")
    void uneSeuleSessionEnCours() {
        SessionVideo premiere = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));
        dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            premiere.rejoindre(prestataire, T0.plusSeconds(20))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ouvrir(
            SessionVideo.proposer(demande, client, prestataire, T0.plusMinutes(1))
                .rejoindre(prestataire, T0.plusMinutes(1).plusSeconds(5)))))
            .isInstanceOf(ConflitSessionVideoException.class);
    }

    @Test
    @DisplayName("l'index ne gêne pas une nouvelle proposition : plusieurs sessions closes et une proposée coexistent")
    void plusieursSessionsDansLeTemps() {
        SessionVideo premiere = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));
        dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            premiere.refuser(prestataire, T0.plusSeconds(10))));

        assertThatCode(() -> dansUneTransaction(() -> adapter.ouvrir(
            SessionVideo.proposer(demande, prestataire, client, T0.plusMinutes(5)))))
            .doesNotThrowAnyException();
        assertThat(adapter.findByDemandeId(demande)).hasSize(2);
    }

    @Test
    @DisplayName("une proposition expirée n'est plus ouverte, mais reste PROPOSEE en base : le domaine tranche")
    void expirationTrancheeParLeDomaine() {
        SessionVideo proposee = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));

        assertThat(adapter.findOuverteByDemandeId(demande, T0.plusSeconds(30))).get()
            .extracting(SessionVideo::getId).isEqualTo(proposee.getId());
        assertThat(adapter.findOuverteByDemandeId(demande, T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1)))
            .as("expirée : la demande est libre, alors que la ligne existe toujours")
            .isEmpty();
        assertThat(adapter.findById(proposee.getId())).get()
            .extracting(SessionVideo::getStatut).isEqualTo(StatutSessionVideo.PROPOSEE);
    }

    @Test
    @DisplayName("une session close n'est jamais « ouverte », quelle que soit l'heure")
    void sessionCloseJamaisOuverte() {
        SessionVideo proposee = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));
        dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            proposee.terminer(client, T0.plusSeconds(5))));

        assertThat(adapter.findOuverteByDemandeId(demande, T0.plusSeconds(6))).isEmpty();
    }

    @Test
    @DisplayName("journal : de la plus récente à la plus ancienne, et cloisonné par demande")
    void journal() {
        UUID autreDemande = demande(client, prestataire);
        SessionVideo ancienne = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, client, prestataire, T0)));
        dansUneTransaction(() -> adapter.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            ancienne.refuser(prestataire, T0.plusSeconds(10))));
        SessionVideo recente = dansUneTransaction(
            () -> adapter.ouvrir(SessionVideo.proposer(demande, prestataire, client, T0.plusHours(1))));
        dansUneTransaction(() -> adapter.ouvrir(SessionVideo.proposer(autreDemande, client, prestataire, T0.plusHours(2))));

        assertThat(adapter.findByDemandeId(demande)).extracting(SessionVideo::getId)
            .containsExactly(recente.getId(), ancienne.getId());
        assertThat(adapter.findByDemandeId(autreDemande)).hasSize(1);
        assertThat(adapter.findByDemandeId(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("V30 refuse une session avec soi-même, même en contournant le domaine")
    void participantsDistincts() {
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO sessions_video (id, demande_id, initiateur_id, destinataire_id, statut, proposee_le) "
                + "VALUES (?, ?, ?, ?, 'PROPOSEE', ?)",
            UUID.randomUUID(), demande, client, client, java.sql.Timestamp.valueOf(T0.withNano(0))))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("V30 refuse un statut inconnu et des dates qui contredisent le statut")
    void coherenceStatutEtDates() {
        assertThatThrownBy(() -> inserer("EN_DIRECT", null, null))
            .as("statut hors StatutSessionVideo").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("EN_COURS", null, null))
            .as("en cours sans date de participation").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("PROPOSEE", T0.plusSeconds(20), null))
            .as("proposée mais déjà rejointe").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("TERMINEE", T0.plusSeconds(20), null))
            .as("terminée sans date de clôture").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("REFUSEE", T0.plusSeconds(20), T0.plusSeconds(30)))
            .as("refusée mais rejointe").isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("V30 refuse une conversation qui se termine avant d'avoir commencé")
    void chronologie() {
        assertThatThrownBy(() -> inserer("EN_COURS", T0.minusSeconds(1), null))
            .as("rejointe avant d'être proposée").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("TERMINEE", T0.plusSeconds(20), T0.plusSeconds(10)))
            .as("close avant d'être rejointe").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer("REFUSEE", null, T0.minusSeconds(1)))
            .as("close avant d'être proposée").isInstanceOf(DataIntegrityViolationException.class);
    }

    private int inserer(String statut, LocalDateTime rejointeLe, LocalDateTime closeLe) {
        return jdbc.update(
            "INSERT INTO sessions_video (id, demande_id, initiateur_id, destinataire_id, statut, proposee_le, "
                + "rejointe_le, close_le) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), demande, client, prestataire, statut, java.sql.Timestamp.valueOf(T0.withNano(0)),
            rejointeLe == null ? null : java.sql.Timestamp.valueOf(rejointeLe.withNano(0)),
            closeLe == null ? null : java.sql.Timestamp.valueOf(closeLe.withNano(0)));
    }

    @SuppressWarnings("unchecked")
    private <T> T dansUneTransaction(Supplier<T> action) {
        return (T) transaction.execute(statut -> action.get());
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        comptesCrees.add(id);
        return id;
    }

    private UUID demande(UUID clientId, UUID prestataireId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) "
            + "VALUES (?, ?, ?, ?, ?, ?)", id, clientId, prestataireId, "PLOMBERIE", "Fuite sous l'évier", "EN_COURS");
        demandesCreees.add(id);
        return id;
    }
}

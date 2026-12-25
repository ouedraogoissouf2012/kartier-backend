package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code DossierKycPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V15 comprise). Ce qu'un faux ne
 * peut pas prouver : l'écriture conditionnelle (une lecture périmée, y compris après un aller-retour
 * PENDING → REJECTED → PENDING, n'écrase rien), la clé primaire qui refuse une seconde première soumission, ces deux
 * cas traduits en {@link ConflitKycException} même quand la seconde transaction est réellement bloquée par la
 * première, les contraintes de V15 et l'aller-retour exact des dates.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DossierKycPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DossierKycPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);

    @Autowired
    private DossierKycPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID prestataire;
    private UUID admin;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        prestataire = utilisateur("PRESTATAIRE");
        admin = utilisateur("ADMIN");
    }

    @Test
    @DisplayName("première soumission : enregistrée, relue à l'identique (dates à la microseconde)")
    void premiereSoumission() {
        DossierKyc soumis = soumission(UUID.randomUUID().toString(), T0);

        DossierKyc enregistre = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumis));

        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(enregistre);
        assertThat(enregistre.getSoumisLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findByPrestataireId(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("une seconde « première soumission » (lecture périmée, double clic) : conflit, la première reste")
    void secondePremiereSoumission() {
        DossierKyc premiere = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));

        assertThatThrownBy(() -> dansUneTransaction(() ->
            adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0.plusSeconds(1)))))
            .isInstanceOf(ConflitKycException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(premiere);
    }

    @Test
    @DisplayName("décision puis resoumission : chaque transition est enregistrée, la décision précédente est effacée")
    void decisionPuisResoumission() {
        DossierKyc soumis = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));
        DossierKyc refuse = dansUneTransaction(() ->
            adapter.enregistrer(soumis, soumis.decider(StatutKyc.REJECTED, admin, "Photo floue", T0.plusHours(1))));
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(refuse);

        DossierKyc resoumis = dansUneTransaction(() ->
            adapter.enregistrer(refuse, refuse.soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PDF, T0.plusHours(2))));
        DossierKyc relu = adapter.findByPrestataireId(prestataire).orElseThrow();

        assertThat(relu).usingRecursiveComparison().isEqualTo(resoumis);
        assertThat(relu.getStatut()).isEqualTo(StatutKyc.PENDING);
        assertThat(relu.getDecidePar()).isNull();
        assertThat(relu.getDecideLe()).isNull();
        assertThat(relu.getMotifRefus()).isNull();
    }

    @Test
    @DisplayName("décision sur une lecture périmée (un autre administrateur a déjà décidé) : conflit, rien n'est écrasé")
    void decisionSurLecturePerimee() {
        DossierKyc soumis = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));
        DossierKyc refuse = dansUneTransaction(() ->
            adapter.enregistrer(soumis, soumis.decider(StatutKyc.REJECTED, admin, "Illisible", T0.plusHours(1))));

        assertThatThrownBy(() -> dansUneTransaction(() ->
            adapter.enregistrer(soumis, soumis.decider(StatutKyc.APPROVED, admin, null, T0.plusHours(2)))))
            .isInstanceOf(ConflitKycException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(refuse);
    }

    @Test
    @DisplayName("aller-retour PENDING → REJECTED → PENDING : une décision prise sur l'ancien document est refusée")
    void decisionSurUnDocumentRemplace() {
        DossierKyc premier = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));
        DossierKyc refuse = dansUneTransaction(() ->
            adapter.enregistrer(premier, premier.decider(StatutKyc.REJECTED, admin, "Illisible", T0.plusHours(1))));
        DossierKyc second = dansUneTransaction(() ->
            adapter.enregistrer(refuse, refuse.soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PNG, T0.plusHours(2))));

        assertThatThrownBy(() -> dansUneTransaction(() ->
            adapter.enregistrer(premier, premier.decider(StatutKyc.APPROVED, admin, null, T0.plusHours(3)))))
            .isInstanceOf(ConflitKycException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(second);
    }

    @Test
    @DisplayName("concurrence réelle : une première soumission bloquée par une autre en cours échoue (409)")
    void premieresSoumissionsConcurrentes() throws Exception {
        String cleGagnante = UUID.randomUUID().toString();

        Throwable echec = concurrentes().jouer(
            () -> adapter.enregistrer(nonSoumis(), soumission(cleGagnante, T0)),
            () -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0.plusSeconds(1))));

        assertThat(echec).isInstanceOf(ConflitKycException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().extracting(DossierKyc::getCleDocument).isEqualTo(cleGagnante);
    }

    @Test
    @DisplayName("concurrence réelle : deux décisions simultanées, la seconde, bloquée, échoue (409) au lieu d'écraser")
    void decisionsConcurrentes() throws Exception {
        DossierKyc soumis = dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));
        UUID autreAdmin = utilisateur("ADMIN");

        Throwable echec = concurrentes().jouer(
            () -> adapter.enregistrer(soumis, soumis.decider(StatutKyc.APPROVED, admin, null, T0.plusHours(1))),
            () -> adapter.enregistrer(soumis, soumis.decider(StatutKyc.REJECTED, autreAdmin, "Faux", T0.plusHours(1))));

        assertThat(echec).isInstanceOf(ConflitKycException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().satisfies(d -> {
            assertThat(d.getStatut()).isEqualTo(StatutKyc.APPROVED);
            assertThat(d.getDecidePar()).isEqualTo(admin);
        });
    }

    @Test
    @DisplayName("file d'examen : les dossiers d'un statut, le plus ancien soumis d'abord")
    void fileDExamen() {
        UUID ancien = utilisateur("PRESTATAIRE");
        UUID recent = utilisateur("PRESTATAIRE");
        UUID decide = utilisateur("PRESTATAIRE");
        dansUneTransaction(() -> adapter.enregistrer(DossierKyc.nonSoumis(recent),
            DossierKyc.nonSoumis(recent).soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PNG, T0.plusDays(30))));
        dansUneTransaction(() -> adapter.enregistrer(DossierKyc.nonSoumis(ancien),
            DossierKyc.nonSoumis(ancien).soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PNG, T0.minusDays(30))));
        DossierKyc aDecider = dansUneTransaction(() -> adapter.enregistrer(DossierKyc.nonSoumis(decide),
            DossierKyc.nonSoumis(decide).soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PNG, T0.minusDays(40))));
        dansUneTransaction(() -> adapter.enregistrer(aDecider, aDecider.decider(StatutKyc.APPROVED, admin, null, T0)));

        assertThat(adapter.findByStatut(StatutKyc.PENDING)).extracting(DossierKyc::getPrestataireId)
            .containsSubsequence(ancien, recent)
            .doesNotContain(decide);
        assertThat(adapter.findByStatut(StatutKyc.APPROVED)).extracting(DossierKyc::getPrestataireId).contains(decide);
    }

    @Test
    @DisplayName("les écritures exigent la transaction du use case appelant")
    void ecrituresHorsTransactionRefusees() {
        assertThatThrownBy(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)))
            .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).isEmpty();
    }

    @Test
    @DisplayName("erreurs de programmation : dossiers de deux prestataires, ou état cible NOT_SUBMITTED")
    void erreursDeProgrammation() {
        DossierKyc autre = DossierKyc.nonSoumis(UUID.randomUUID()).soumettre(UUID.randomUUID().toString(), TypeDocumentKyc.PNG, T0);

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), autre)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), nonSoumis())))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("V15 refuse les états incohérents, même écrits sans passer par le domaine")
    void contraintesDeV15() {
        String cle = UUID.randomUUID().toString();
        assertThatThrownBy(() -> inserer(prestataire, "NOT_SUBMITTED", cle, null, null))
            .as("NOT_SUBMITTED n'est jamais enregistré").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "REJECTED", cle, admin, null))
            .as("refus sans motif").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "APPROVED", cle, null, null))
            .as("décision sans décideur").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "PENDING", cle, admin, null))
            .as("attente avec décideur").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "APPROVED", cle, admin, "motif"))
            .as("validation avec motif").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "PENDING", "../../etc/passwd", null, null))
            .as("clé qui n'est pas un UUID").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(prestataire, "PENDING", cle.toUpperCase(), null, null))
            .as("clé non canonique").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> inserer(UUID.randomUUID(), "PENDING", cle, null, null))
            .as("prestataire inexistant").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).isEmpty();
    }

    @Test
    @DisplayName("deux dossiers ne partagent jamais une clé de document")
    void cleUnique() {
        String cle = UUID.randomUUID().toString();
        UUID autre = utilisateur("PRESTATAIRE");
        inserer(prestataire, "PENDING", cle, null, null);

        assertThatThrownBy(() -> inserer(autre, "PENDING", cle, null, null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un utilisateur qui a un dossier ne se supprime pas en silence : sa pièce doit d'abord être effacée du disque")
    void suppressionDeLUtilisateurRefusee() {
        dansUneTransaction(() -> adapter.enregistrer(nonSoumis(), soumission(UUID.randomUUID().toString(), T0)));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", prestataire))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private DossierKyc nonSoumis() {
        return DossierKyc.nonSoumis(prestataire);
    }

    private DossierKyc soumission(String cle, LocalDateTime le) {
        return nonSoumis().soumettre(cle, TypeDocumentKyc.JPEG, le);
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private TransactionsConcurrentes concurrentes() {
        return new TransactionsConcurrentes(transaction, jdbc);
    }

    private void inserer(UUID prestataireId, String statut, String cle, UUID decidePar, String motif) {
        boolean decide = decidePar != null;
        jdbc.update("INSERT INTO kyc_dossiers (prestataire_id, statut, cle_document, type_document, soumis_le, "
                + "decide_le, decide_par, motif_refus) VALUES (?, ?, ?, 'PNG', ?, ?, ?, ?)",
            prestataireId, statut, cle, T0, decide ? T0.plusHours(1) : null, decidePar, motif);
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }
}

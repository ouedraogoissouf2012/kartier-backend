package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DonneesEligibilite;
import com.kartier.domain.model.certification.Eligibilite;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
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

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code CertificationPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V28 comprise). Ce qu'un faux
 * ne peut pas prouver : l'écriture conditionnelle (une lecture périmée, y compris après un aller-retour
 * DEMANDEE → REFUSEE → DEMANDEE, n'écrase rien), la clé primaire qui refuse une seconde première demande, ces deux cas
 * traduits en {@link ConflitCertificationException} même quand la seconde transaction est réellement bloquée par la
 * première, les contraintes de V28, l'aller-retour exact des dates, et le fait qu'une transition refusée ne laisse
 * aucune ligne d'historique.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CertificationPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CertificationPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);

    @Autowired
    private CertificationPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private final List<UUID> comptesCrees = new ArrayList<>();
    private UUID prestataire;
    private UUID admin;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        prestataire = utilisateur("PRESTATAIRE");
        admin = utilisateur("ADMIN");
    }

    /**
     * Le conteneur PostgreSQL d'{@code AvecPostgresReel} est partagé par toutes les classes d'IT, sans remise à zéro
     * entre elles : les comptes laissés ici alimenteraient la liste d'administration qu'un autre parcours mesure
     * ({@code RequetesParListeParcoursIT.utilisateursAdmin} — vérifié : sans ce nettoyage, il échoue). Chaque test
     * efface donc ce qu'il a créé, dans l'ordre qu'imposent les clés étrangères : l'historique, les dossiers, puis
     * les comptes.
     */
    @AfterEach
    void effacerCeQueCeTestACree() {
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM certification_historique WHERE prestataire_id = ? OR auteur_id = ?",
                compte, compte);
        }
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM certifications WHERE prestataire_id = ? OR prise_en_revue_par = ? "
                + "OR decidee_par = ?", compte, compte, compte);
        }
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM users WHERE id = ?", compte);
        }
        comptesCrees.clear();
    }

    @Test
    @DisplayName("première demande : enregistrée, relue à l'identique (dates à la microseconde), journalisée")
    void premiereDemande() {
        Certification demandee = demande(T0);

        Certification enregistree = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demandee));

        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(enregistree);
        assertThat(enregistree.getDemandeeLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findByPrestataireId(UUID.randomUUID())).isEmpty();
        assertThat(adapter.findHistorique(prestataire)).singleElement().satisfies(evenement -> {
            assertThat(evenement.statut()).isEqualTo(StatutCertification.DEMANDEE);
            assertThat(evenement.auteurId()).isEqualTo(prestataire);
            assertThat(evenement.survenuLe()).isEqualTo(T0.withNano(123_456_000));
            assertThat(evenement.motif()).isNull();
        });
    }

    @Test
    @DisplayName("une seconde « première demande » (lecture périmée, double clic) : conflit, la première reste")
    void secondePremiereDemande() {
        Certification premiere = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0.plusSeconds(1)))))
            .isInstanceOf(ConflitCertificationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(premiere);
        assertThat(adapter.findHistorique(prestataire)).as("la demande refusée n'est pas journalisée").hasSize(1);
    }

    @Test
    @DisplayName("parcours complet : chaque transition enregistrée, l'historique les porte toutes dans l'ordre")
    void parcoursComplet() {
        Certification demandee = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));
        Certification enRevue = dansUneTransaction(() -> adapter.enregistrer(demandee,
            demandee.appliquerDecisionAdmin(StatutCertification.EN_REVUE, admin, null, T0.plusHours(1))));
        Certification refusee = dansUneTransaction(() -> adapter.enregistrer(enRevue,
            enRevue.appliquerDecisionAdmin(StatutCertification.REFUSEE, admin, "Justificatifs incomplets", T0.plusHours(2))));

        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(refusee);
        assertThat(adapter.findHistorique(prestataire))
            .extracting(EvenementCertification::statut)
            .containsExactly(StatutCertification.DEMANDEE, StatutCertification.EN_REVUE, StatutCertification.REFUSEE);
        assertThat(adapter.findHistorique(prestataire))
            .extracting(EvenementCertification::auteurId)
            .containsExactly(prestataire, admin, admin);
        assertThat(adapter.findHistorique(prestataire).get(2).motif()).isEqualTo("Justificatifs incomplets");
    }

    @Test
    @DisplayName("nouvelle demande après un refus : la décision est effacée de l'état, pas de l'historique")
    void nouvelleDemandeApresRefus() {
        Certification demandee = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));
        Certification refusee = dansUneTransaction(() -> adapter.enregistrer(demandee,
            demandee.appliquerDecisionAdmin(StatutCertification.REFUSEE, admin, "Illisible", T0.plusHours(1))));
        LocalDateTime reprise = T0.plusHours(1).plus(Certification.DELAI_NOUVELLE_DEMANDE);

        Certification redemandee = dansUneTransaction(() ->
            adapter.enregistrer(refusee, refusee.demander(eligible(reprise), reprise)));
        Certification relue = adapter.findByPrestataireId(prestataire).orElseThrow();

        assertThat(relue).usingRecursiveComparison().isEqualTo(redemandee);
        assertThat(relue.getStatut()).isEqualTo(StatutCertification.DEMANDEE);
        assertThat(relue.getDecideePar()).isNull();
        assertThat(relue.getDecideeLe()).isNull();
        assertThat(relue.getMotifRefus()).isNull();
        assertThat(adapter.findHistorique(prestataire)).extracting(EvenementCertification::statut).containsExactly(
            StatutCertification.DEMANDEE, StatutCertification.REFUSEE, StatutCertification.DEMANDEE);
    }

    @Test
    @DisplayName("décision sur une lecture périmée (un autre administrateur a déjà décidé) : conflit, rien n'est écrasé")
    void decisionSurLecturePerimee() {
        Certification demandee = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));
        Certification refusee = dansUneTransaction(() -> adapter.enregistrer(demandee,
            demandee.appliquerDecisionAdmin(StatutCertification.REFUSEE, admin, "Illisible", T0.plusHours(1))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(demandee,
            demandee.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, admin, null, T0.plusHours(2)))))
            .isInstanceOf(ConflitCertificationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(refusee);
        assertThat(adapter.findHistorique(prestataire)).as("la décision refusée n'est pas journalisée").hasSize(2);
    }

    /**
     * La condition d'écriture porte sur la date de demande, et pas seulement sur le statut : après un aller-retour
     * DEMANDEE → REFUSEE → DEMANDEE, une décision prise sur la première demande retrouverait le statut DEMANDEE et
     * s'appliquerait à la seconde si la date n'entrait pas dans la condition.
     */
    @Test
    @DisplayName("aller-retour DEMANDEE → REFUSEE → DEMANDEE : une décision prise sur la première demande est refusée")
    void decisionSurUneDemandeRemplacee() {
        Certification premiere = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));
        Certification refusee = dansUneTransaction(() -> adapter.enregistrer(premiere,
            premiere.appliquerDecisionAdmin(StatutCertification.REFUSEE, admin, "Illisible", T0.plusHours(1))));
        LocalDateTime reprise = T0.plusHours(1).plus(Certification.DELAI_NOUVELLE_DEMANDE);
        Certification seconde = dansUneTransaction(() ->
            adapter.enregistrer(refusee, refusee.demander(eligible(reprise), reprise)));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(premiere,
            premiere.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, admin, null, reprise.plusHours(1)))))
            .isInstanceOf(ConflitCertificationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get().usingRecursiveComparison().isEqualTo(seconde);
    }

    @Test
    @DisplayName("concurrence réelle : une première demande bloquée par une autre en cours échoue (409)")
    void premieresDemandesConcurrentes() throws Exception {
        Throwable echec = concurrentes().jouer(
            () -> adapter.enregistrer(nonDemandee(), demande(T0)),
            () -> adapter.enregistrer(nonDemandee(), demande(T0.plusSeconds(1))));

        assertThat(echec).isInstanceOf(ConflitCertificationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get()
            .extracting(Certification::getDemandeeLe).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findHistorique(prestataire)).hasSize(1);
    }

    @Test
    @DisplayName("concurrence réelle : deux décisions simultanées, la seconde, bloquée, échoue (409) au lieu d'écraser")
    void decisionsConcurrentes() throws Exception {
        Certification demandee = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));

        Throwable echec = concurrentes().jouer(
            () -> adapter.enregistrer(demandee,
                demandee.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, admin, null, T0.plusHours(1))),
            () -> adapter.enregistrer(demandee,
                demandee.appliquerDecisionAdmin(StatutCertification.REFUSEE, admin, "Illisible", T0.plusHours(2))));

        assertThat(echec).isInstanceOf(ConflitCertificationException.class);
        assertThat(adapter.findByPrestataireId(prestataire)).get()
            .extracting(Certification::getStatut).isEqualTo(StatutCertification.CERTIFIEE);
        assertThat(adapter.findHistorique(prestataire)).as("une seule décision journalisée").hasSize(2);
    }

    @Test
    @DisplayName("file d'examen : la demande la plus ancienne d'abord, sans les autres statuts")
    void fileDExamen() {
        UUID ancien = insererDemande(utilisateur("PRESTATAIRE"), "DEMANDEE", T0);
        UUID recent = insererDemande(utilisateur("PRESTATAIRE"), "DEMANDEE", T0.plusHours(5));
        UUID certifie = insererDemande(utilisateur("PRESTATAIRE"), "CERTIFIEE", T0.plusHours(1));

        List<UUID> file = toute(StatutCertification.DEMANDEE).stream().map(Certification::getPrestataireId).toList();

        assertThat(file).containsSubsequence(ancien, recent).doesNotContain(certifie);
        assertThat(toute(StatutCertification.CERTIFIEE).stream().map(Certification::getPrestataireId)).contains(certifie);
    }

    @Test
    @DisplayName("un refus sans motif est refusé par la base : la règle du domaine y est doublée (V28)")
    void refusSansMotifRefuseParLaBase() {
        UUID autre = utilisateur("PRESTATAIRE");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO certifications (prestataire_id, statut, demandee_le, "
                + "decidee_le, decidee_par) VALUES (?, 'REFUSEE', ?, ?, ?)",
            autre, Timestamp.valueOf(T0.withNano(0)), Timestamp.valueOf(T0.withNano(0).plusHours(1)), admin))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un dossier seulement demandé ne peut pas porter de prise en revue (V28)")
    void demandeeSansRevue() {
        UUID autre = utilisateur("PRESTATAIRE");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO certifications (prestataire_id, statut, demandee_le, "
                + "prise_en_revue_le, prise_en_revue_par) VALUES (?, 'DEMANDEE', ?, ?, ?)",
            autre, Timestamp.valueOf(T0.withNano(0)), Timestamp.valueOf(T0.withNano(0).plusHours(1)), admin))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * L'auteur d'une demande est le prestataire lui-même : la clé étrangère de l'historique vers {@code users} doit
     * laisser la suppression en cascade s'appliquer (NO ACTION), là où un RESTRICT l'aurait refusée avant la cascade.
     */
    @Test
    @DisplayName("supprimer un prestataire efface son dossier et son historique, sans buter sur l'auteur des demandes")
    void suppressionDuPrestataire() {
        dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));

        jdbc.update("DELETE FROM users WHERE id = ?", prestataire);

        assertThat(adapter.findByPrestataireId(prestataire)).isEmpty();
        assertThat(adapter.findHistorique(prestataire)).isEmpty();
    }

    /** Un administrateur dont une décision est tracée ne se supprime pas : la trace de qui a décidé ne se perd pas. */
    @Test
    @DisplayName("supprimer un administrateur qui a décidé est refusé")
    void suppressionDeLAdministrateurRefusee() {
        Certification demandee = dansUneTransaction(() -> adapter.enregistrer(nonDemandee(), demande(T0)));
        dansUneTransaction(() -> adapter.enregistrer(demandee,
            demandee.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, admin, null, T0.plusHours(1))));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", admin))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Certification nonDemandee() {
        return Certification.nonDemandee(prestataire);
    }

    private Certification demande(LocalDateTime le) {
        return nonDemandee().demander(eligible(le), le);
    }

    /** Une éligibilité complète : ce test porte sur la persistance, pas sur les critères. */
    private static Eligibilite eligible(LocalDateTime maintenant) {
        return Eligibilite.evaluer(DonneesEligibilite.de(StatutKyc.APPROVED, maintenant.minusDays(365),
            new StatistiquesEvaluations(20, 100)), maintenant);
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private TransactionsConcurrentes concurrentes() {
        return new TransactionsConcurrentes(transaction, jdbc);
    }

    private UUID insererDemande(UUID prestataireId, String statut, LocalDateTime demandeeLe) {
        boolean decide = !"DEMANDEE".equals(statut);
        jdbc.update("INSERT INTO certifications (prestataire_id, statut, demandee_le, decidee_le, decidee_par, "
                + "motif_refus) VALUES (?, ?, ?, ?, ?, ?)",
            prestataireId, statut, Timestamp.valueOf(demandeeLe),
            decide ? Timestamp.valueOf(demandeeLe.plusHours(1)) : null, decide ? admin : null,
            "REFUSEE".equals(statut) ? "Justificatifs incomplets" : null);
        return prestataireId;
    }

    /** Toute la file d'un statut, page après page (la base est partagée : elle peut dépasser une page). */
    private List<Certification> toute(StatutCertification statut) {
        List<Certification> tous = new ArrayList<>();
        Pagination pagination = new Pagination(Pagination.TAILLE_MAX, null);
        for (int garde = 0; garde < 1_000; garde++) {
            Tranche<Certification> page = adapter.findByStatut(statut, pagination);
            tous.addAll(page.elements());
            if (page.curseurSuivant().isEmpty()) {
                return tous;
            }
            pagination = new Pagination(Pagination.TAILLE_MAX, page.suivant());
        }
        throw new AssertionError("plus de 1 000 pages : les curseurs ne progressent pas");
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        comptesCrees.add(id);
        return id;
    }
}

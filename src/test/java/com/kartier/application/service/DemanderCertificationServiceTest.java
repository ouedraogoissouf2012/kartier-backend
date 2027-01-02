package com.kartier.application.service;

import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Dépôt d'une demande de badge (#38) : seul un prestataire actif dépose, et seulement s'il remplit tous les critères.
 * L'enregistrement porte la demande et sa ligne d'historique.
 */
class DemanderCertificationServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryUserStore users;
    private InMemoryCertificationStore certifications;
    private InMemoryDossierKycStore dossiersKyc;
    private InMemoryProfileStore profils;
    private com.kartier.application.fake.HorlogeDeTest horloge;
    private DemanderCertificationService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        certifications = new InMemoryCertificationStore();
        dossiersKyc = new InMemoryDossierKycStore();
        profils = new InMemoryProfileStore();
        horloge = new com.kartier.application.fake.HorlogeDeTest(MAINTENANT);
        service = new DemanderCertificationService(users, certifications, certifications, dossiersKyc, profils, horloge);
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().createdAt(MAINTENANT.minusDays(200)).build());
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.admin(ADMIN));
    }

    private void eligible() {
        dossiersKyc.existe(DossierKyc.builder().prestataireId(PRESTATAIRE).statut(StatutKyc.APPROVED)
            .cleDocument(CLE).typeDocument(TypeDocumentKyc.PNG).soumisLe(MAINTENANT.minusDays(100))
            .decideLe(MAINTENANT.minusDays(99)).decidePar(ADMIN).build());
        for (int i = 0; i < 12; i++) {
            profils.existe(Evaluation.builder().id(UUID.randomUUID()).demandeId(UUID.randomUUID())
                .evaluateurId(CLIENT).evaluateurNom("Awa Cliente").evalueId(PRESTATAIRE).note(5)
                .commentaire("Travail soigne").createdAt(MAINTENANT.minusDays(30))
                .revealedAt(MAINTENANT.minusDays(29)).build());
        }
    }

    @Test
    @DisplayName("un prestataire eligible depose sa demande : dossier DEMANDEE enregistre et journalise")
    void demandeDeposee() {
        eligible();

        Certification demande = service.execute(PRESTATAIRE);

        assertThat(demande.getStatut()).isEqualTo(StatutCertification.DEMANDEE);
        assertThat(demande.getDemandeeLe()).isEqualTo(MAINTENANT);
        assertThat(certifications.enregistrements()).hasSize(1);
        assertThat(certifications.findHistorique(PRESTATAIRE)).singleElement()
            .satisfies(evenement -> {
                assertThat(evenement.statut()).isEqualTo(StatutCertification.DEMANDEE);
                assertThat(evenement.auteurId()).as("la demande est au nom du prestataire").isEqualTo(PRESTATAIRE);
            });
    }

    @Test
    @DisplayName("un critere manquant refuse la demande, et rien n'est enregistre")
    void criteresNonRemplis() {
        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.CRITERES_CERTIFICATION_NON_REMPLIS);
        assertThat(certifications.enregistrements()).isEmpty();
    }

    /**
     * L'état du dossier prime sur les critères : un prestataire déjà certifié doit lire « vous portez déjà le badge »
     * et non la liste de ses critères, même s'il n'en remplit plus un seul.
     */
    @Test
    @DisplayName("un prestataire deja certifie lit le bon refus, sans que ses criteres soient consultes")
    void dejaCertifie() {
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.CERTIFIEE).demandeeLe(MAINTENANT.minusDays(40))
            .decideeLe(MAINTENANT.minusDays(35)).decideePar(ADMIN).build());

        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.DEJA_CERTIFIE);
    }

    @Test
    @DisplayName("une demande pendant l'examen est refusee")
    void examenEnCours() {
        eligible();
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.EN_REVUE).demandeeLe(MAINTENANT.minusDays(3))
            .priseEnRevueLe(MAINTENANT.minusDays(2)).priseEnRevuePar(ADMIN).build());

        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.CERTIFICATION_EN_COURS);
    }

    @Test
    @DisplayName("apres un refus : refusee avant le delai, acceptee une fois le delai ecoule")
    void nouvelleDemandeApresRefus() {
        eligible();
        LocalDateTime refusLe = MAINTENANT.minusDays(5);
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.REFUSEE).demandeeLe(MAINTENANT.minusDays(10))
            .decideeLe(refusLe).decideePar(ADMIN).motifRefus("Anciennete insuffisante").build());

        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.NOUVELLE_DEMANDE_TROP_TOT);

        horloge.regler(refusLe.plus(Certification.DELAI_NOUVELLE_DEMANDE));
        assertThat(service.execute(PRESTATAIRE).getStatut()).isEqualTo(StatutCertification.DEMANDEE);
        assertThat(certifications.findHistorique(PRESTATAIRE))
            .as("le refus precedent reste dans l'historique, la nouvelle demande s'y ajoute")
            .hasSize(2);
    }

    @Test
    @DisplayName("une modification concurrente du dossier remonte en conflit")
    void modificationConcurrente() {
        eligible();
        certifications.echouerAuProchainEnregistrement(ConflitCertificationException.dossierModifie());

        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.MODIFICATION_CONCURRENTE);
    }

    @Test
    @DisplayName("un client, un administrateur ou un prestataire desactive ne depose pas de demande")
    void reserveAuxPrestatairesActifs() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder()
            .createdAt(MAINTENANT.minusDays(200)).actif(false).build());

        assertThatThrownBy(() -> service.execute(CLIENT)).isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(ADMIN)).isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(PRESTATAIRE)).isInstanceOf(AccesCertificationRefuseException.class);
    }
}

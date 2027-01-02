package com.kartier.application.service;

import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.CritereCertification;
import com.kartier.domain.model.certification.SituationCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le prestataire consulte son badge (#38) : son dossier et, critère par critère, ce qui lui manque. Les sources de
 * l'éligibilité sont celles du KYC (#8), de la date d'inscription et des évaluations révélées (#7) ; une note encore
 * cachée par le double aveugle n'y entre pas.
 */
class GetCertificationServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID INCONNU = UUID.fromString("dddddddd-0000-0000-0000-00000000000d");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryUserStore users;
    private InMemoryCertificationStore certifications;
    private InMemoryDossierKycStore dossiersKyc;
    private InMemoryProfileStore profils;
    private GetCertificationService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        certifications = new InMemoryCertificationStore();
        dossiersKyc = new InMemoryDossierKycStore();
        profils = new InMemoryProfileStore();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new GetCertificationService(users, certifications, dossiersKyc, profils, horloge);
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().createdAt(MAINTENANT.minusDays(200)).build());
        users.existe(Utilisateurs.client(CLIENT));
    }

    private void kycValide() {
        dossiersKyc.existe(DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.APPROVED)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PNG)
            .soumisLe(MAINTENANT.minusDays(100))
            .decideLe(MAINTENANT.minusDays(99))
            .decidePar(UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a"))
            .build());
    }

    /** {@code nombre} évaluations de {@code note}, toutes révélées avant l'instant de lecture. */
    private void evaluationsRevelees(int nombre, int note) {
        for (int i = 0; i < nombre; i++) {
            profils.existe(Evaluation.builder()
                .id(UUID.randomUUID())
                .demandeId(UUID.randomUUID())
                .evaluateurId(CLIENT)
                .evaluateurNom("Awa Cliente")
                .evalueId(PRESTATAIRE)
                .note(note)
                .commentaire("Travail soigne")
                .createdAt(MAINTENANT.minusDays(30))
                .revealedAt(MAINTENANT.minusDays(29))
                .build());
        }
    }

    @Test
    @DisplayName("sans demande, sans KYC ni evaluation : NON_DEMANDEE, trois criteres manquants, demande impossible")
    void situationVierge() {
        SituationCertification situation = service.execute(PRESTATAIRE);

        assertThat(situation.certification().getStatut()).isEqualTo(StatutCertification.NON_DEMANDEE);
        assertThat(situation.certification().getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(situation.eligibilite().remplis())
            .as("le compte a 200 jours : seule l'anciennete est acquise")
            .containsExactly(CritereCertification.ANCIENNETE);
        assertThat(situation.eligibilite().manquants()).containsExactlyInAnyOrder(
            CritereCertification.KYC_VALIDE, CritereCertification.EVALUATIONS, CritereCertification.NOTE_MOYENNE);
        assertThat(situation.peutDemander()).isFalse();
    }

    @Test
    @DisplayName("un compte tout neuf sans rien : aucun critere rempli")
    void compteNeufEtVierge() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().createdAt(MAINTENANT.minusDays(1)).build());

        assertThat(service.execute(PRESTATAIRE).eligibilite().remplis()).isEmpty();
    }

    @Test
    @DisplayName("tous les criteres remplis et aucun dossier : la demande est ouverte")
    void eligibleEtSansDossier() {
        kycValide();
        evaluationsRevelees(12, 5);

        SituationCertification situation = service.execute(PRESTATAIRE);

        assertThat(situation.eligibilite().complete()).isTrue();
        assertThat(situation.peutDemander()).isTrue();
    }

    @Test
    @DisplayName("un dossier en cours ferme la demande, meme si tous les criteres sont remplis")
    void eligibleMaisExamenEnCours() {
        kycValide();
        evaluationsRevelees(12, 5);
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.DEMANDEE).demandeeLe(MAINTENANT.minusDays(2)).build());

        SituationCertification situation = service.execute(PRESTATAIRE);

        assertThat(situation.certification().getStatut()).isEqualTo(StatutCertification.DEMANDEE);
        assertThat(situation.eligibilite().complete()).isTrue();
        assertThat(situation.peutDemander()).as("l'administration a deja le dossier").isFalse();
    }

    @Test
    @DisplayName("apres un refus, la demande reste fermee tant que le delai court")
    void refuseeAvantLeDelai() {
        kycValide();
        evaluationsRevelees(12, 5);
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.REFUSEE).demandeeLe(MAINTENANT.minusDays(10))
            .decideeLe(MAINTENANT.minusDays(5)).decideePar(UUID.randomUUID()).motifRefus("Motif").build());

        SituationCertification situation = service.execute(PRESTATAIRE);

        assertThat(situation.peutDemander()).isFalse();
        assertThat(situation.certification().prochaineDemandePossibleLe()).isPresent();
    }

    @Test
    @DisplayName("un dossier KYC en attente ne vaut pas validation : le critere manque")
    void kycEnAttenteNeVautPasValidation() {
        dossiersKyc.existe(DossierKyc.builder().prestataireId(PRESTATAIRE).statut(StatutKyc.PENDING)
            .cleDocument(CLE).typeDocument(TypeDocumentKyc.PNG).soumisLe(MAINTENANT.minusDays(1)).build());
        evaluationsRevelees(12, 5);

        assertThat(service.execute(PRESTATAIRE).eligibilite().manquants())
            .containsExactly(CritereCertification.KYC_VALIDE);
    }

    /**
     * Une note encore cachée ne doit ni compter ni peser dans la moyenne : sinon un prestataire deviendrait éligible
     * grâce à des évaluations que personne ne peut encore voir, et l'inverse serait encore pire — devenir éligible
     * puis cesser de l'être à la révélation.
     */
    @Test
    @DisplayName("les evaluations non encore revelees (#7) ne comptent pas dans les criteres")
    void lesNotesCacheesNeComptentPas() {
        kycValide();
        for (int i = 0; i < 12; i++) {
            profils.existe(Evaluation.builder().id(UUID.randomUUID()).demandeId(UUID.randomUUID())
                .evaluateurId(CLIENT).evaluateurNom("Awa Cliente").evalueId(PRESTATAIRE).note(5)
                .commentaire("Cachee").createdAt(MAINTENANT.minusDays(1))
                .revealedAt(MAINTENANT.plusDays(3)).build());
        }

        assertThat(service.execute(PRESTATAIRE).eligibilite().manquants())
            .containsExactlyInAnyOrder(CritereCertification.EVALUATIONS, CritereCertification.NOTE_MOYENNE);
    }

    @Test
    @DisplayName("un compte trop recent ne remplit pas le critere d'anciennete")
    void compteTropRecent() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().createdAt(MAINTENANT.minusDays(10)).build());
        kycValide();
        evaluationsRevelees(12, 5);

        assertThat(service.execute(PRESTATAIRE).eligibilite().manquants())
            .containsExactly(CritereCertification.ANCIENNETE);
    }

    @Test
    @DisplayName("un client ou un compte inconnu recoit le meme refus : l'API ne confirme aucune existence")
    void reserveAuxPrestataires() {
        assertThatThrownBy(() -> service.execute(CLIENT)).isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(INCONNU)).isInstanceOf(AccesCertificationRefuseException.class);
    }
}

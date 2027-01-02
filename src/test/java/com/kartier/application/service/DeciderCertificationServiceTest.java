package com.kartier.application.service;

import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.DeciderCertificationUseCase.Command;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.exception.CertificationIntrouvableException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.exception.DecisionCertificationInvalideException;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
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
 * Prise en revue et décision d'un administrateur sur une demande de badge (#38) : seul un administrateur actif agit,
 * un refus exige un motif, le prestataire est notifié d'une décision mais pas d'une prise en revue, et l'attribution
 * du badge marque le compte vérifié (source de la métrique VERIFICATION du Trust Score, #6).
 */
class DeciderCertificationServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final UUID AUTRE_ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000b");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final LocalDateTime DEMANDEE_LE = LocalDateTime.of(2026, 12, 20, 9, 0);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryUserStore users;
    private InMemoryCertificationStore certifications;
    private RecordingNotificationPort notifications;
    private DeciderCertificationService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        certifications = new InMemoryCertificationStore();
        notifications = new RecordingNotificationPort();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new DeciderCertificationService(users, users, certifications, certifications, notifications, horloge);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.admin(AUTRE_ADMIN));
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().verifie(false).build());
    }

    private void demandeEnAttente() {
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.DEMANDEE).demandeeLe(DEMANDEE_LE).build());
    }

    private Certification executer(StatutCertification cible, String motif) {
        return service.execute(new Command(ADMIN, PRESTATAIRE, cible, motif));
    }

    @Test
    @DisplayName("prise en revue : dossier EN_REVUE, journalise, et aucune notification au prestataire")
    void priseEnRevue() {
        demandeEnAttente();

        Certification enRevue = executer(StatutCertification.EN_REVUE, null);

        assertThat(enRevue.getStatut()).isEqualTo(StatutCertification.EN_REVUE);
        assertThat(enRevue.getPriseEnRevuePar()).isEqualTo(ADMIN);
        assertThat(enRevue.getPriseEnRevueLe()).isEqualTo(MAINTENANT);
        assertThat(notifications.envoyees()).as("une prise en revue n'est pas une decision").isEmpty();
        assertThat(certifications.findHistorique(PRESTATAIRE)).last()
            .satisfies(e -> assertThat(e.statut()).isEqualTo(StatutCertification.EN_REVUE));
    }

    @Test
    @DisplayName("certification : badge attribue, compte marque verifie, prestataire notifie")
    void certification() {
        demandeEnAttente();

        Certification certifiee = executer(StatutCertification.CERTIFIEE, null);

        assertThat(certifiee.getStatut()).isEqualTo(StatutCertification.CERTIFIEE);
        assertThat(certifiee.porteLeBadge()).isTrue();
        assertThat(users.findById(PRESTATAIRE)).get().extracting(User::isVerifie).isEqualTo(true);
        assertThat(notifications.envoyees()).singleElement()
            .extracting(Notification::destinataireId).isEqualTo(PRESTATAIRE);
    }

    /**
     * Le compte déjà vérifié ne doit pas être rebasculé : {@code basculerVerification} aurait dé-vérifié le compte,
     * ce qui aurait retiré la métrique VERIFICATION du Trust Score au moment même où le badge est attribué.
     */
    @Test
    @DisplayName("certification d'un compte deja verifie : il reste verifie, aucune bascule")
    void certificationDUnComptedejaVerifie() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().verifie(true).build());
        demandeEnAttente();

        executer(StatutCertification.CERTIFIEE, null);

        assertThat(users.findById(PRESTATAIRE)).get().extracting(User::isVerifie).isEqualTo(true);
    }

    @Test
    @DisplayName("refus : motif enregistre, notification qui le reprend, compte non marque verifie")
    void refus() {
        demandeEnAttente();

        Certification refusee = executer(StatutCertification.REFUSEE, "Les references ne sont pas verifiables");

        assertThat(refusee.getMotifRefus()).isEqualTo("Les references ne sont pas verifiables");
        assertThat(users.findById(PRESTATAIRE)).get().extracting(User::isVerifie).isEqualTo(false);
        assertThat(notifications.envoyees()).singleElement()
            .extracting(Notification::message, org.assertj.core.api.InstanceOfAssertFactories.STRING)
            .contains("Les references ne sont pas verifiables");
    }

    @Test
    @DisplayName("un refus sans motif est refuse, et rien n'est enregistre")
    void refusSansMotif() {
        demandeEnAttente();

        assertThatThrownBy(() -> executer(StatutCertification.REFUSEE, "   "))
            .isInstanceOf(DecisionCertificationInvalideException.class);
        assertThat(certifications.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("un dossier deja decide ne se redecide pas")
    void dossierDejaDecide() {
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.CERTIFIEE).demandeeLe(DEMANDEE_LE)
            .decideeLe(DEMANDEE_LE.plusDays(1)).decideePar(ADMIN).build());

        assertThatThrownBy(() -> executer(StatutCertification.REFUSEE, "Trop tard"))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_CERTIFICATION_IMPOSSIBLE);
    }

    @Test
    @DisplayName("un prestataire qui n'a jamais demande le badge : 404, aucune decision possible")
    void dossierIntrouvable() {
        assertThatThrownBy(() -> executer(StatutCertification.CERTIFIEE, null))
            .isInstanceOf(CertificationIntrouvableException.class);
    }

    @Test
    @DisplayName("un client, un prestataire ou un administrateur desactive ne decide pas")
    void reserveAuxAdministrateursActifs() {
        demandeEnAttente();
        users.existe(Utilisateurs.admin(AUTRE_ADMIN).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Command(CLIENT, PRESTATAIRE, StatutCertification.CERTIFIEE, null)))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PRESTATAIRE, StatutCertification.CERTIFIEE, null)))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Command(AUTRE_ADMIN, PRESTATAIRE, StatutCertification.CERTIFIEE, null)))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThat(certifications.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("une modification concurrente du dossier remonte en conflit, sans notification")
    void modificationConcurrente() {
        demandeEnAttente();
        certifications.echouerAuProchainEnregistrement(ConflitCertificationException.dossierModifie());

        assertThatThrownBy(() -> executer(StatutCertification.CERTIFIEE, null))
            .isInstanceOf(ConflitCertificationException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.MODIFICATION_CONCURRENTE);
        assertThat(notifications.envoyees()).isEmpty();
    }
}

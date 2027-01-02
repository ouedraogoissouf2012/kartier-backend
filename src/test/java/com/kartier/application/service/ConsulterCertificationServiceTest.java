package com.kartier.application.service;

import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ConsulterCertificationUseCase.Query;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.exception.CertificationIntrouvableException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DossierCertification;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lecture d'un dossier de badge par un administrateur (#38) : l'état courant et l'historique complet des actions.
 * C'est le critère « historique des décisions admin » de l'issue : il doit dire qui a décidé quoi, quand et pourquoi.
 */
class ConsulterCertificationServiceTest {

    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final UUID AUTRE_ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000b");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryUserStore users;
    private InMemoryCertificationStore certifications;
    private ConsulterCertificationService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        certifications = new InMemoryCertificationStore();
        service = new ConsulterCertificationService(users, certifications);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.admin(AUTRE_ADMIN));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
    }

    /**
     * Un parcours complet écrit par les transitions du domaine, pas à la main : l'historique attendu est celui que
     * produit réellement une suite demande → revue → refus.
     */
    private Certification parcoursJusquAuRefus() {
        Certification demandee = Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.DEMANDEE).demandeeLe(T0).build();
        certifications.enregistrer(Certification.nonDemandee(PRESTATAIRE), demandee);
        Certification enRevue = demandee.appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, T0.plusHours(2));
        certifications.enregistrer(demandee, enRevue);
        Certification refusee = enRevue.appliquerDecisionAdmin(StatutCertification.REFUSEE, AUTRE_ADMIN,
            "Justificatifs incomplets", T0.plusDays(1));
        certifications.enregistrer(enRevue, refusee);
        return refusee;
    }

    @Test
    @DisplayName("le dossier et son historique complet, de la plus ancienne action a la plus recente")
    void dossierEtHistorique() {
        Certification refusee = parcoursJusquAuRefus();

        DossierCertification dossier = service.execute(new Query(ADMIN, PRESTATAIRE));

        assertThat(dossier.certification()).isEqualTo(refusee);
        assertThat(dossier.historique()).extracting(EvenementCertification::statut).containsExactly(
            StatutCertification.DEMANDEE, StatutCertification.EN_REVUE, StatutCertification.REFUSEE);
        assertThat(dossier.historique()).extracting(EvenementCertification::auteurId).containsExactly(
            PRESTATAIRE, ADMIN, AUTRE_ADMIN);
        assertThat(dossier.historique().get(2).motif()).isEqualTo("Justificatifs incomplets");
    }

    @Test
    @DisplayName("l'historique n'est pas modifiable par son lecteur")
    void historiqueImmuable() {
        parcoursJusquAuRefus();

        DossierCertification dossier = service.execute(new Query(ADMIN, PRESTATAIRE));

        assertThatThrownBy(() -> dossier.historique().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("un prestataire qui n'a jamais demande le badge : 404")
    void dossierIntrouvable() {
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, PRESTATAIRE)))
            .isInstanceOf(CertificationIntrouvableException.class);
    }

    @Test
    @DisplayName("un client, un prestataire ou un administrateur desactive ne consulte pas le dossier")
    void reserveAuxAdministrateursActifs() {
        parcoursJusquAuRefus();
        users.existe(Utilisateurs.admin(AUTRE_ADMIN).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Query(CLIENT, PRESTATAIRE)))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(PRESTATAIRE, PRESTATAIRE)))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(AUTRE_ADMIN, PRESTATAIRE)))
            .isInstanceOf(AccesCertificationRefuseException.class);
    }
}

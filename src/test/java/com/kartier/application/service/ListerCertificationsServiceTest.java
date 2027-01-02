package com.kartier.application.service;

import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ListerCertificationsUseCase.Query;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * File d'examen des administrateurs (#38) : les dossiers de badge d'un statut, la demande la plus ancienne d'abord,
 * par pages (#32).
 */
class ListerCertificationsServiceTest {

    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryUserStore users;
    private InMemoryCertificationStore certifications;
    private ListerCertificationsService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        certifications = new InMemoryCertificationStore();
        service = new ListerCertificationsService(users, certifications);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
    }

    private static Certification demande(UUID prestataireId, StatutCertification statut, LocalDateTime demandeeLe) {
        Certification.Builder dossier = Certification.builder().prestataireId(prestataireId).statut(statut)
            .demandeeLe(demandeeLe);
        if (statut == StatutCertification.EN_REVUE) {
            dossier.priseEnRevueLe(demandeeLe.plusHours(1)).priseEnRevuePar(ADMIN);
        }
        if (statut == StatutCertification.CERTIFIEE || statut == StatutCertification.REFUSEE) {
            dossier.decideeLe(demandeeLe.plusDays(1)).decideePar(ADMIN)
                .motifRefus(statut == StatutCertification.REFUSEE ? "Motif" : null);
        }
        return dossier.build();
    }

    @Test
    @DisplayName("dossiers demandes, la demande la plus ancienne d'abord, sans les autres statuts")
    void fileDAttente() {
        Certification recent = demande(UUID.randomUUID(), StatutCertification.DEMANDEE, T0.plusHours(5));
        Certification ancien = demande(UUID.randomUUID(), StatutCertification.DEMANDEE, T0);
        certifications.existe(recent);
        certifications.existe(ancien);
        certifications.existe(demande(UUID.randomUUID(), StatutCertification.CERTIFIEE, T0.minusDays(1)));

        assertThat(service.execute(new Query(ADMIN, StatutCertification.DEMANDEE, Pagination.premiere())).elements())
            .containsExactly(ancien, recent);
    }

    @Test
    @DisplayName("la file se lit par pages, dans l'ordre, sans doublon ni oubli (#32)")
    void pagination() {
        Certification premier = demande(UUID.randomUUID(), StatutCertification.DEMANDEE, T0);
        Certification deuxieme = demande(UUID.randomUUID(), StatutCertification.DEMANDEE, T0.plusHours(1));
        Certification troisieme = demande(UUID.randomUUID(), StatutCertification.DEMANDEE, T0.plusHours(2));
        certifications.existe(troisieme);
        certifications.existe(premier);
        certifications.existe(deuxieme);

        Tranche<Certification> page = service.execute(
            new Query(ADMIN, StatutCertification.DEMANDEE, new Pagination(2, null)));
        assertThat(page.elements()).containsExactly(premier, deuxieme);
        assertThat(page.curseurSuivant()).isPresent();

        Tranche<Certification> suite = service.execute(
            new Query(ADMIN, StatutCertification.DEMANDEE, new Pagination(2, page.suivant())));
        assertThat(suite.elements()).containsExactly(troisieme);
        assertThat(suite.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("chaque statut enregistre a sa file : en revue, certifies et refuses se listent aussi")
    void lesAutresStatutsSeListent() {
        certifications.existe(demande(UUID.randomUUID(), StatutCertification.EN_REVUE, T0));
        certifications.existe(demande(UUID.randomUUID(), StatutCertification.REFUSEE, T0.plusHours(1)));

        assertThat(service.execute(new Query(ADMIN, StatutCertification.EN_REVUE, Pagination.premiere())).elements())
            .hasSize(1);
        assertThat(service.execute(new Query(ADMIN, StatutCertification.REFUSEE, Pagination.premiere())).elements())
            .hasSize(1);
    }

    @Test
    @DisplayName("NON_DEMANDEE n'est pas un statut enregistre : la demander est une erreur de programmation")
    void statutNonEnregistre() {
        assertThatThrownBy(() -> service.execute(
            new Query(ADMIN, StatutCertification.NON_DEMANDEE, Pagination.premiere())))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, null, Pagination.premiere())))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un client, un prestataire ou un administrateur desactive ne lit pas la file")
    void reserveAuxAdministrateursActifs() {
        users.existe(Utilisateurs.admin(ADMIN).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Query(CLIENT, StatutCertification.DEMANDEE, Pagination.premiere())))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(
            new Query(PRESTATAIRE, StatutCertification.DEMANDEE, Pagination.premiere())))
            .isInstanceOf(AccesCertificationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, StatutCertification.DEMANDEE, Pagination.premiere())))
            .isInstanceOf(AccesCertificationRefuseException.class);
    }
}

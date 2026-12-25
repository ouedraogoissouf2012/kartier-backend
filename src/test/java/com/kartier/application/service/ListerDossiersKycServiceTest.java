package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ListerDossiersKycUseCase.Query;
import com.kartier.domain.exception.AccesKycRefuseException;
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

/** File d'examen des administrateurs (#8) : les dossiers d'un statut, le plus ancien soumis d'abord. */
class ListerDossiersKycServiceTest {

    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryUserStore users;
    private InMemoryDossierKycStore dossiers;
    private ListerDossiersKycService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        dossiers = new InMemoryDossierKycStore();
        service = new ListerDossiersKycService(users, dossiers);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
    }

    @Test
    @DisplayName("dossiers en attente, le plus ancien soumis d'abord, sans les autres statuts")
    void fileDAttente() {
        DossierKyc recent = dossier(StatutKyc.PENDING, T0.plusHours(5));
        DossierKyc ancien = dossier(StatutKyc.PENDING, T0);
        dossiers.existe(recent);
        dossiers.existe(ancien);
        dossiers.existe(dossier(StatutKyc.APPROVED, T0.minusDays(1)));

        assertThat(service.execute(new Query(ADMIN, StatutKyc.PENDING))).containsExactly(ancien, recent);
    }

    @Test
    @DisplayName("un non-administrateur ne liste pas les dossiers : refusé (403)")
    void nonAdministrateurRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(PRESTATAIRE, StatutKyc.PENDING)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), StatutKyc.PENDING)))
            .isInstanceOf(AccesKycRefuseException.class);
    }

    @Test
    @DisplayName("NOT_SUBMITTED n'est pas un statut de dossier enregistré : erreur de programmation")
    void statutNonSoumisInterdit() {
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, StatutKyc.NOT_SUBMITTED)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static DossierKyc dossier(StatutKyc statut, LocalDateTime soumisLe) {
        boolean decide = statut != StatutKyc.PENDING;
        return DossierKyc.builder()
            .prestataireId(UUID.randomUUID())
            .statut(statut)
            .cleDocument(UUID.randomUUID().toString())
            .typeDocument(TypeDocumentKyc.PNG)
            .soumisLe(soumisLe)
            .decideLe(decide ? soumisLe.plusHours(1) : null)
            .decidePar(decide ? ADMIN : null)
            .build();
    }
}

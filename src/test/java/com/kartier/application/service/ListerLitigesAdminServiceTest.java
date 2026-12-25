package com.kartier.application.service;

import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ListerLitigesAdminUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** File d'examen des litiges (#9) : réservée aux administrateurs actifs, le plus ancien ouvert d'abord. */
class ListerLitigesAdminServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryUserStore users;
    private ListerLitigesAdminService service;
    private Litige ancienEnArbitrage;
    private Litige recentEnMediation;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        InMemoryLitigeStore litiges = new InMemoryLitigeStore();
        service = new ListerLitigesAdminService(users, litiges);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.client(CLIENT));
        recentEnMediation = Litiges.enMediation(Litiges.ouvert(UUID.randomUUID(), demande(), CLIENT, T.plusDays(1)), T.plusDays(2));
        ancienEnArbitrage = Litiges.enArbitrage(Litiges.enMediation(Litiges.ouvert(UUID.randomUUID(), demande(), CLIENT, T),
            T.plusHours(1)), T.plusDays(4));
        litiges.existe(recentEnMediation);
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), demande(), CLIENT, T.minusDays(1)));
        litiges.existe(ancienEnArbitrage);
    }

    @Test
    @DisplayName("les litiges aux statuts demandés, le plus ancien ouvert d'abord")
    void file() {
        assertThat(service.execute(new ListerLitigesAdminUseCase.Query(ADMIN, Set.of(StatutLitige.MEDIATION, StatutLitige.ARBITRATION))))
            .containsExactly(ancienEnArbitrage, recentEnMediation);
        assertThat(service.execute(new ListerLitigesAdminUseCase.Query(ADMIN, Set.of(StatutLitige.MEDIATION))))
            .containsExactly(recentEnMediation);
    }

    @Test
    @DisplayName("un compte qui n'est pas administrateur actif : 403")
    void reserveAuxAdministrateurs() {
        users.existe(Utilisateurs.admin(ADMIN).toBuilder().actif(false).build());
        for (UUID compte : new UUID[] {CLIENT, ADMIN, UUID.randomUUID()}) {
            assertThatThrownBy(() -> service.execute(new ListerLitigesAdminUseCase.Query(compte, Set.of(StatutLitige.OPEN))))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessage("Réservé aux administrateurs");
        }
    }

    @Test
    @DisplayName("au moins un statut")
    void auMoinsUnStatut() {
        assertThatThrownBy(() -> new ListerLitigesAdminUseCase.Query(ADMIN, Set.of()))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static Demande demande() {
        return Litiges.demande(UUID.randomUUID(), CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, T.minusDays(2));
    }
}

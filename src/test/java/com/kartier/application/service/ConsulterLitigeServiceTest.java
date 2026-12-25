package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ConsulterLitigeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Litige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lecture d'un litige (#9) : les deux participants de la demande et les administrateurs actifs. Un tiers reçoit le
 * même refus qu'un litige inexistant ; un administrateur, lui, apprend qu'il n'existe pas (404).
 */
class ConsulterLitigeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID ADMIN_INACTIF = UUID.fromString("adadadad-0000-0000-0000-000000000002");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000005");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 0);

    private ConsulterLitigeService service;
    private Litige litige;

    @BeforeEach
    void setUp() {
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        InMemoryLitigeStore litiges = new InMemoryLitigeStore();
        InMemoryUserStore users = new InMemoryUserStore();
        service = new ConsulterLitigeService(litiges, demandes, users);
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.client(TIERS));
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.admin(ADMIN_INACTIF).toBuilder().actif(false).build());
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, T);
        demandes.existe(demande);
        litige = Litiges.ouvert(LITIGE, demande, CLIENT, T);
        litiges.existe(litige);
    }

    @Test
    @DisplayName("l'auteur, la partie mise en cause et un administrateur actif lisent le litige")
    void autorises() {
        for (UUID lecteur : new UUID[] {CLIENT, PRESTATAIRE, ADMIN}) {
            assertThat(service.execute(new ConsulterLitigeUseCase.Query(LITIGE, lecteur))).isSameAs(litige);
        }
    }

    @Test
    @DisplayName("un tiers, ou un administrateur désactivé, reçoit le refus d'un litige inexistant (403)")
    void tiers() {
        for (UUID lecteur : new UUID[] {TIERS, ADMIN_INACTIF}) {
            assertThatThrownBy(() -> service.execute(new ConsulterLitigeUseCase.Query(LITIGE, lecteur)))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessage("Litige inaccessible");
        }
        assertThatThrownBy(() -> service.execute(new ConsulterLitigeUseCase.Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Litige inaccessible");
    }

    @Test
    @DisplayName("litige inexistant pour un administrateur : 404")
    void introuvablePourUnAdministrateur() {
        assertThatThrownBy(() -> service.execute(new ConsulterLitigeUseCase.Query(UUID.randomUUID(), ADMIN)))
            .isInstanceOf(LitigeIntrouvableException.class);
    }
}

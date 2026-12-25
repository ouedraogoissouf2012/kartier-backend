package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ListerLitigesDemandeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.DemandeIntrouvableException;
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

/** Litiges d'une demande (#9) : c'est ainsi que la partie mise en cause retrouve le litige ouvert contre elle. */
class ListerLitigesDemandeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 0);

    private ListerLitigesDemandeService service;
    private Litige retire;
    private Litige enCours;

    @BeforeEach
    void setUp() {
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        InMemoryLitigeStore litiges = new InMemoryLitigeStore();
        InMemoryUserStore users = new InMemoryUserStore();
        service = new ListerLitigesDemandeService(demandes, litiges, users);
        users.existe(Utilisateurs.client(TIERS));
        users.existe(Utilisateurs.admin(ADMIN));
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, T);
        demandes.existe(demande);
        retire = Litiges.retire(Litiges.ouvert(UUID.randomUUID(), demande, CLIENT, T), T.plusHours(1));
        enCours = Litiges.ouvert(UUID.randomUUID(), demande, PRESTATAIRE, T.plusHours(2));
        litiges.existe(retire);
        litiges.existe(enCours);
        Demande autre = Litiges.demande(UUID.randomUUID(), CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, T);
        demandes.existe(autre);
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), autre, CLIENT, T));
    }

    @Test
    @DisplayName("participants et administrateurs : tous les litiges de la demande, retirés compris, le plus récent d'abord")
    void autorises() {
        for (UUID lecteur : new UUID[] {CLIENT, PRESTATAIRE, ADMIN}) {
            assertThat(service.execute(new ListerLitigesDemandeUseCase.Query(DEMANDE, lecteur)))
                .containsExactly(enCours, retire);
        }
    }

    @Test
    @DisplayName("un tiers, ou une demande inexistante : 403 identique")
    void tiers() {
        assertThatThrownBy(() -> service.execute(new ListerLitigesDemandeUseCase.Query(DEMANDE, TIERS)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertThatThrownBy(() -> service.execute(new ListerLitigesDemandeUseCase.Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Demande inaccessible");
    }

    @Test
    @DisplayName("demande inexistante pour un administrateur : 404")
    void introuvablePourUnAdministrateur() {
        assertThatThrownBy(() -> service.execute(new ListerLitigesDemandeUseCase.Query(UUID.randomUUID(), ADMIN)))
            .isInstanceOf(DemandeIntrouvableException.class);
    }
}

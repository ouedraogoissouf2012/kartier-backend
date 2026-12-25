package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ConsulterSituationLitigieuseUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.SituationLitigieuse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Situation des fonds d'une demande au regard de ses litiges (#5, #9), pour un administrateur. */
class ConsulterSituationLitigieuseServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryUserStore users;
    private InMemoryLitigeStore litiges;
    private ConsulterSituationLitigieuseService service;
    private Demande demande;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        litiges = new InMemoryLitigeStore();
        service = new ConsulterSituationLitigieuseService(users, demandes, litiges);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.client(CLIENT));
        demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, CLOTURE);
        demandes.existe(demande);
    }

    @Test
    @DisplayName("aucun litige : fonds libres ; fin du délai de signalement 7 jours après la clôture")
    void libre() {
        SituationLitigieuse situation = service.execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, DEMANDE));

        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.LIBRE);
        assertThat(situation.finDuDelaiDeSignalement()).contains(CLOTURE.plusDays(7));
    }

    @Test
    @DisplayName("litige en cours : fonds bloqués ; tranché : décision à appliquer ; litiges d'autres demandes ignorés")
    void bloquepuisTranche() {
        Litige ouvert = Litiges.ouvert(UUID.randomUUID(), demande, CLIENT, CLOTURE.plusDays(1));
        litiges.existe(ouvert);
        Demande autre = Litiges.demande(UUID.randomUUID(), CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, CLOTURE);
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), autre, PRESTATAIRE, CLOTURE));

        assertThat(service.execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, DEMANDE)).fondsBloques()).isTrue();

        litiges.modifieEnBase(Litiges.tranche(Litiges.enMediation(ouvert, CLOTURE.plusDays(2)), BeneficiaireDecision.CLIENT, 0,
            ADMIN, CLOTURE.plusDays(3)));
        SituationLitigieuse situation = service.execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, DEMANDE));
        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.DECISION_A_APPLIQUER);
        assertThat(situation.decision()).get().extracting(d -> d.enFaveurDe()).isEqualTo(BeneficiaireDecision.CLIENT);
    }

    @Test
    @DisplayName("réservé aux administrateurs actifs (403) ; demande inexistante : 404")
    void refus() {
        assertThatThrownBy(() -> service.execute(new ConsulterSituationLitigieuseUseCase.Query(CLIENT, DEMANDE)))
            .isInstanceOf(AccesLitigeRefuseException.class);
        assertThatThrownBy(() -> service.execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, UUID.randomUUID())))
            .isInstanceOf(DemandeIntrouvableException.class);
        users.existe(Utilisateurs.admin(ADMIN).toBuilder().actif(false).build());
        assertThatThrownBy(() -> service.execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, DEMANDE)))
            .isInstanceOf(AccesLitigeRefuseException.class);
    }
}

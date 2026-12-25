package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.port.in.GetRevueDemandeUseCase.Query;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutRevue;
import com.kartier.domain.model.VueRevue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lecture de la revue d'une demande par l'un de ses participants (#7) : sa propre note toujours, celle de l'autre
 * partie seulement une fois révélée, d'après l'horloge injectée.
 */
class GetRevueDemandeServiceTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime ECHEANCE = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final LocalDateTime PENDANT = LocalDateTime.of(2026, 12, 21, 8, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryProfileStore evaluations;
    private HorlogeDeTest horloge;
    private GetRevueDemandeService service;
    private Evaluation duPrestataire;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        evaluations = new InMemoryProfileStore();
        horloge = new HorlogeDeTest(PENDANT);
        service = new GetRevueDemandeService(demandes, evaluations, horloge);
        demandes.existe(Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.TERMINEE)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build());
        duPrestataire = Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .evaluateurId(PRESTATAIRE)
            .evalueId(CLIENT)
            .note(1)
            .commentaire("Client injoignable")
            .createdAt(PENDANT.minusHours(3))
            .revealedAt(ECHEANCE)
            .build();
        evaluations.existe(duPrestataire);
    }

    @Test
    @DisplayName("avant l'échéance, le client qui n'a pas noté ne voit pas la note du prestataire")
    void noteCacheeAuClient() {
        VueRevue vue = service.execute(new Query(DEMANDE, CLIENT));

        assertThat(vue.role()).isEqualTo(ParticipantDemande.CLIENT);
        assertThat(vue.statut()).isEqualTo(StatutRevue.A_NOTER);
        assertThat(vue.echeance()).isEqualTo(ECHEANCE);
        assertThat(vue.noteRecue()).isNull();
        assertThat(vue.noteDonnee()).isNull();
    }

    @Test
    @DisplayName("le prestataire voit sa propre note, en attente de la révélation")
    void auteurVoitSaNote() {
        VueRevue vue = service.execute(new Query(DEMANDE, PRESTATAIRE));

        assertThat(vue.statut()).isEqualTo(StatutRevue.EN_ATTENTE);
        assertThat(vue.noteDonnee()).isEqualTo(duPrestataire);
        assertThat(vue.noteRecue()).isNull();
    }

    @Test
    @DisplayName("à l'échéance, d'après l'horloge injectée, la note du prestataire est révélée au client")
    void revelationALEcheance() {
        horloge.regler(ECHEANCE.minusSeconds(1));
        assertThat(service.execute(new Query(DEMANDE, CLIENT)).noteRecue()).isNull();

        horloge.regler(ECHEANCE);
        VueRevue vue = service.execute(new Query(DEMANDE, CLIENT));

        assertThat(vue.statut()).isEqualTo(StatutRevue.REVELEE);
        assertThat(vue.noteRecue()).isEqualTo(duPrestataire);
    }

    @Test
    @DisplayName("lecture seule : la demande n'est pas verrouillée")
    void sansVerrou() {
        service.execute(new Query(DEMANDE, CLIENT));

        assertThat(demandes.verrouillees()).isEmpty();
    }

    @Test
    @DisplayName("étranger à la demande : accès refusé")
    void intrus() {
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, INTRUS)))
            .isInstanceOf(AccesDemandeRefuseException.class);
    }

    @Test
    @DisplayName("demande introuvable : 404")
    void introuvable() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(DemandeIntrouvableException.class);
    }
}

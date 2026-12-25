package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryPositionSuiviStore;
import com.kartier.application.port.in.GetDernierePositionUseCase.Query;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Dernière position connue, pour un client qui ouvre l'écran de suivi en cours de route (#11) : seulement pour le
 * client de la demande, seulement pendant l'intervention, jamais une position expirée, même non encore purgée.
 */
class GetDernierePositionServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 13, 30);

    private InMemoryDemandeStore demandes;
    private InMemoryPositionSuiviStore positions;
    private GetDernierePositionService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        positions = new InMemoryPositionSuiviStore();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new GetDernierePositionService(demandes, positions, horloge);
    }

    @Test
    @DisplayName("le client lit la dernière position de moins de 4 h")
    void leClientLit() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        PositionSuivi position = position(MAINTENANT.minusHours(4).plusNanos(1_000));
        positions.existe(position);

        assertThat(service.execute(new Query(DEMANDE, CLIENT))).contains(position);
    }

    @Test
    @DisplayName("aucune position publiée : rien")
    void aucunePosition() {
        demandes.existe(demande(StatutDemande.EN_COURS));

        assertThat(service.execute(new Query(DEMANDE, CLIENT))).isEmpty();
    }

    @Test
    @DisplayName("position de 4 h exactement : expirée, rien, même si la purge ne l'a pas encore effacée")
    void expiree() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusHours(4)));

        assertThat(service.execute(new Query(DEMANDE, CLIENT))).isEmpty();
    }

    @ParameterizedTest(name = "demande {0}")
    @EnumSource(value = StatutDemande.class, names = "EN_COURS", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("demande hors intervention : rien, même s'il reste une position récente")
    void horsIntervention(StatutDemande statut) {
        demandes.existe(demande(statut));
        positions.existe(position(MAINTENANT.minusMinutes(1)));

        assertThat(service.execute(new Query(DEMANDE, CLIENT))).isEmpty();
    }

    @Test
    @DisplayName("le prestataire ne lit pas sa propre position par cette route")
    void prestataireRefuse() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusMinutes(1)));

        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, PRESTATAIRE)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Seul le client de la demande suit la position du prestataire");
    }

    @Test
    @DisplayName("tiers et demande inexistante : même refus")
    void tiersEtInexistante() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusMinutes(1)));

        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, TIERS)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
    }

    @Test
    @DisplayName("lecture seule : rien n'est écrit ni effacé")
    void lectureSeule() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusHours(5)));

        service.execute(new Query(DEMANDE, CLIENT));

        assertThat(positions.enregistrements()).isEmpty();
        assertThat(positions.effacements()).isEmpty();
        assertThat(positions.purges()).isEmpty();
    }

    private static PositionSuivi position(LocalDateTime recueLe) {
        return new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), recueLe);
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .build();
    }
}

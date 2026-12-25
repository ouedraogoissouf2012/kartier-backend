package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryPositionSuiviStore;
import com.kartier.application.fake.RecordingDiffusionPosition;
import com.kartier.application.port.in.PublierPositionUseCase.Command;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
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
 * Publication de la position du prestataire (#11) : orchestration (verrou de la demande, contrôles, intervalle
 * minimal, enregistrement, puis diffusion). Les règles détaillées sont dans {@code PositionSuiviTest}. Une position
 * refusée n'est ni enregistrée ni diffusée ; une position diffusée a toujours été enregistrée d'abord.
 */
class PublierPositionServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 9, 30);

    private InMemoryDemandeStore demandes;
    private InMemoryPositionSuiviStore positions;
    private RecordingDiffusionPosition diffusion;
    private PublierPositionService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        positions = new InMemoryPositionSuiviStore();
        diffusion = new RecordingDiffusionPosition();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new PublierPositionService(demandes, positions, positions, diffusion, horloge);
    }

    @Test
    @DisplayName("le prestataire publie : position datée par l'horloge du serveur, enregistrée puis diffusée, demande verrouillée")
    void publication() {
        demandes.existe(demande(StatutDemande.EN_COURS));

        PositionSuivi publiee = service.execute(new Command(DEMANDE, PRESTATAIRE, 5.3364, -4.0267));

        PositionSuivi attendue = new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), MAINTENANT);
        assertThat(publiee).isEqualTo(attendue);
        assertThat(positions.enregistrements()).containsExactly(attendue);
        assertThat(diffusion.diffusees()).containsExactly(attendue);
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
    }

    @Test
    @DisplayName("une nouvelle position remplace la précédente : seule la dernière est conservée")
    void remplacement() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusSeconds(10)));

        service.execute(new Command(DEMANDE, PRESTATAIRE, 5.34, -4.01));

        assertThat(positions.toutes()).containsExactly(new PositionSuivi(DEMANDE, new GeoLocation(5.34, -4.01), MAINTENANT));
    }

    @Test
    @DisplayName("2 s exactement après la précédente : acceptée")
    void intervalleRespecte() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.existe(position(MAINTENANT.minusSeconds(2)));

        service.execute(new Command(DEMANDE, PRESTATAIRE, 5.34, -4.01));

        assertThat(diffusion.diffusees()).hasSize(1);
    }

    @Test
    @DisplayName("moins de 2 s après la précédente : refusée, ni enregistrée ni diffusée, la précédente reste")
    void tropFrequente() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        PositionSuivi precedente = position(MAINTENANT.minusSeconds(1));
        positions.existe(precedente);

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 5.34, -4.01)))
            .isInstanceOf(PublicationTropFrequenteException.class);

        assertRienEcritNiDiffuse();
        assertThat(positions.toutes()).containsExactly(precedente);
    }

    @Test
    @DisplayName("un tiers est refusé, sans rien écrire ni diffuser")
    void tiersRefuse() {
        demandes.existe(demande(StatutDemande.EN_COURS));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, TIERS, 5.3, -4.0)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertRienEcritNiDiffuse();
    }

    @Test
    @DisplayName("demande inexistante : même refus qu'un tiers (on n'apprend pas quels identifiants existent)")
    void demandeInexistante() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 5.3, -4.0)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertRienEcritNiDiffuse();
    }

    @Test
    @DisplayName("le client de la demande ne publie pas : refusé, rien n'est écrit ni diffusé")
    void clientRefuse() {
        demandes.existe(demande(StatutDemande.EN_COURS));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT, 5.3, -4.0)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Seul le prestataire de la demande publie sa position");
        assertRienEcritNiDiffuse();
    }

    @ParameterizedTest(name = "demande {0}")
    @EnumSource(value = StatutDemande.class, names = "EN_COURS", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("demande hors intervention : 409, rien n'est écrit ni diffusé")
    void horsIntervention(StatutDemande statut) {
        demandes.existe(demande(statut));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 5.3, -4.0)))
            .isInstanceOf(ConflitSuiviException.class);
        assertRienEcritNiDiffuse();
    }

    @Test
    @DisplayName("coordonnées hors bornes : refusées, rien n'est écrit ni diffusé")
    void coordonneesInvalides() {
        demandes.existe(demande(StatutDemande.EN_COURS));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, -90.5, -4.0)))
            .isInstanceOf(CoordonneesInvalidesException.class);
        assertRienEcritNiDiffuse();
    }

    @Test
    @DisplayName("échec de l'enregistrement : rien n'est diffusé (diffuser vient après enregistrer)")
    void echecEnregistrement() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        positions.echouerAuProchainEnregistrement(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 5.3, -4.0)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(diffusion.diffusees()).isEmpty();
    }

    private void assertRienEcritNiDiffuse() {
        assertThat(positions.enregistrements()).isEmpty();
        assertThat(diffusion.diffusees()).isEmpty();
    }

    private static PositionSuivi position(LocalDateTime recueLe) {
        return new PositionSuivi(DEMANDE, new GeoLocation(5.30, -4.00), recueLe);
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

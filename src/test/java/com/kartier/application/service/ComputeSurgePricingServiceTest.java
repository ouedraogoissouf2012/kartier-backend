package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryTensionQuartier;
import com.kartier.application.fake.InMemoryTensionQuartier.Appel;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.QuartierIntrouvableException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.User;
import com.kartier.domain.model.surge.GrilleSurge;
import com.kartier.domain.model.surge.MajorationSurge;
import com.kartier.domain.model.surge.SurgePricing;
import com.kartier.domain.model.surge.TensionQuartier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Surge pricing d'un quartier (#14) : le service mesure l'offre et la demande sur les 24 heures qui précèdent
 * l'instant de l'horloge injectée, puis applique la grille de référence. Les règles de comptage (statut, rattachement
 * géographique, prestataires disponibles) sont celles du port, vérifiées sur PostgreSQL par
 * {@code TensionQuartierPersistenceAdapterIT} ; le faux en mémoire les applique à l'identique.
 */
class ComputeSurgePricingServiceTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 10, 0);
    private static final UUID ANGRE = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID RIVIERA = UUID.fromString("40000000-0000-0000-0000-000000000002");
    private static final double[] CENTRE_ANGRE = {5.3950, -3.9890};
    private static final double[] CENTRE_RIVIERA = {5.3700, -3.9650};

    private InMemoryTensionQuartier tensions;
    private HorlogeDeTest horloge;
    private ComputeSurgePricingService service;

    @BeforeEach
    void setUp() {
        tensions = new InMemoryTensionQuartier();
        tensions.quartier(ANGRE, "Angré", "Abidjan", CENTRE_ANGRE[0], CENTRE_ANGRE[1], 2.0);
        tensions.quartier(RIVIERA, "Riviera", "Abidjan", CENTRE_RIVIERA[0], CENTRE_RIVIERA[1], 2.0);
        horloge = new HorlogeDeTest(T0);
        service = new ComputeSurgePricingService(tensions, horloge);
    }

    @Test
    @DisplayName("8 demandes ouvertes pour 2 prestataires à Angré : ratio 4, palier 1, ×1,25, sur les 24 h qui précèdent l'horloge")
    void resultat() {
        prestataires(ANGRE, 2);
        demandes(CENTRE_ANGRE, 8, T0.minusHours(1));

        SurgePricing surge = service.execute(ANGRE);

        assertThat(surge.tension()).isEqualTo(new TensionQuartier(ANGRE, "Angré", "Abidjan", 8, 2));
        assertThat(surge.fenetreDebut()).isEqualTo(T0.minusHours(24));
        assertThat(surge.fenetreFin()).isEqualTo(T0);
        assertThat(surge.grille()).isEqualTo(GrilleSurge.REFERENCE);
        assertThat(surge.majoration()).isEqualTo(new MajorationSurge(new BigDecimal("4.00"), 1, new BigDecimal("1.25"), false));
        assertThat(tensions.appels()).containsExactly(new Appel(ANGRE, T0.minusHours(24), T0));
    }

    @Test
    @DisplayName("la fenêtre suit l'horloge : 3 jours plus tard, elle a glissé d'autant")
    void fenetreGlissante() {
        horloge.regler(T0.plusDays(3));

        SurgePricing surge = service.execute(ANGRE);

        assertThat(surge.fenetreDebut()).isEqualTo(T0.plusDays(2));
        assertThat(surge.fenetreFin()).isEqualTo(T0.plusDays(3));
        assertThat(tensions.appels()).containsExactly(new Appel(ANGRE, T0.plusDays(2), T0.plusDays(3)));
    }

    @Test
    @DisplayName("instant de lecture tronqué à la microseconde, précision des dates en base : les bornes y sont représentables")
    void fenetreALaMicroseconde() {
        horloge.regler(T0.plusNanos(123_456_789));

        SurgePricing surge = service.execute(ANGRE);

        assertThat(surge.fenetreFin()).isEqualTo(T0.plusNanos(123_456_000));
        assertThat(surge.fenetreDebut()).isEqualTo(T0.plusNanos(123_456_000).minusHours(24));
    }

    @Test
    @DisplayName("bornes incluses : créée il y a 24 h tout juste ou à l'instant comptée ; une microseconde plus tôt ou plus tard, non")
    void bornesDeLaFenetre() {
        prestataires(ANGRE, 1);
        demandes(CENTRE_ANGRE, 1, T0.minusHours(24));
        demandes(CENTRE_ANGRE, 1, T0);
        demandes(CENTRE_ANGRE, 1, T0.minusHours(24).minusNanos(1_000));
        demandes(CENTRE_ANGRE, 1, T0.plusNanos(1_000));

        assertThat(service.execute(ANGRE).tension().demandesOuvertes()).isEqualTo(2);
    }

    @Test
    @DisplayName("une demande sort de la fenêtre 24 h après sa création : le surge retombe")
    void retombeAvecLeTemps() {
        prestataires(ANGRE, 1);
        demandes(CENTRE_ANGRE, 4, T0.minusHours(2));
        demandes(CENTRE_ANGRE, 7, T0.minusHours(20));
        assertThat(service.execute(ANGRE).majoration().multiplicateur()).isEqualTo(new BigDecimal("2.00"));

        horloge.regler(T0.plusHours(4).plusNanos(1_000));

        SurgePricing apres = service.execute(ANGRE);
        assertThat(apres.tension().demandesOuvertes()).isEqualTo(4);
        assertThat(apres.majoration().multiplicateur()).isEqualTo(new BigDecimal("1.25"));
    }

    @ParameterizedTest(name = "{0} demandes, {1} prestataires : ×{2}")
    @CsvSource({
        "3,  1, 1.00",
        "4,  1, 1.25",
        "11, 2, 1.50",
        "21, 2, 2.00",
    })
    @DisplayName("chaque palier de la grille de référence, par le service")
    void paliers(int demandes, int prestataires, String multiplicateur) {
        prestataires(ANGRE, prestataires);
        demandes(CENTRE_ANGRE, demandes, T0.minusHours(3));

        assertThat(service.execute(ANGRE).majoration().multiplicateur()).isEqualTo(new BigDecimal(multiplicateur));
    }

    @Test
    @DisplayName("aucun prestataire disponible (inactif, ou sans service disponible) : compté comme un seul, 4 demandes → ×1,25")
    void zeroPrestataire() {
        tensions.prestataire(Utilisateurs.prestataire(UUID.randomUUID()).toBuilder().quartierId(ANGRE).actif(false).build(), true);
        tensions.prestataire(Utilisateurs.prestataire(UUID.randomUUID()).toBuilder().quartierId(ANGRE).build(), false, false);
        tensions.prestataire(Utilisateurs.prestataire(UUID.randomUUID()).toBuilder().quartierId(ANGRE).build());
        demandes(CENTRE_ANGRE, 4, T0.minusHours(1));

        SurgePricing surge = service.execute(ANGRE);

        assertThat(surge.tension().prestatairesDisponibles()).isZero();
        assertThat(surge.majoration()).isEqualTo(new MajorationSurge(new BigDecimal("4.00"), 1, new BigDecimal("1.25"), false));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StatutDemande.class, names = "OUVERTE", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("seules les demandes encore ouvertes pèsent : une demande acceptée, terminée ou annulée ne compte pas")
    void seulesLesDemandesOuvertes(StatutDemande statut) {
        prestataires(ANGRE, 1);
        demandes(CENTRE_ANGRE, 3, T0.minusHours(1));
        tensions.demande(demande(CENTRE_ANGRE[0], CENTRE_ANGRE[1], T0.minusHours(1)).toBuilder().statut(statut).build());

        assertThat(service.execute(ANGRE).majoration().multiplicateur()).isEqualTo(new BigDecimal("1.00"));
    }

    @Test
    @DisplayName("chaque demande pèse sur son quartier seulement : la demande de Riviera ne majore pas Angré")
    void chaqueQuartierLeSien() {
        prestataires(ANGRE, 1);
        prestataires(RIVIERA, 1);
        demandes(CENTRE_ANGRE, 3, T0.minusHours(1));
        demandes(CENTRE_RIVIERA, 4, T0.minusHours(1));

        assertThat(service.execute(ANGRE).majoration().multiplicateur()).isEqualTo(new BigDecimal("1.00"));
        assertThat(service.execute(RIVIERA).majoration().multiplicateur()).isEqualTo(new BigDecimal("1.25"));
    }

    @Test
    @DisplayName("quartier inconnu : QuartierIntrouvableException, qui porte l'identifiant demandé")
    void quartierInconnu() {
        UUID inconnu = UUID.fromString("40000000-0000-0000-0000-0000000000ff");

        assertThatThrownBy(() -> service.execute(inconnu))
            .isInstanceOf(QuartierIntrouvableException.class)
            .hasMessage("Quartier introuvable")
            .extracting(e -> ((QuartierIntrouvableException) e).getQuartierId())
            .isEqualTo(inconnu);
        assertThat(tensions.appels()).containsExactly(new Appel(inconnu, T0.minusHours(24), T0));
    }

    private void prestataires(UUID quartier, int nombre) {
        for (int i = 0; i < nombre; i++) {
            User compte = Utilisateurs.prestataire(UUID.randomUUID()).toBuilder().quartierId(quartier).build();
            tensions.prestataire(compte, false, true);
        }
    }

    private void demandes(double[] point, int nombre, LocalDateTime creeeLe) {
        for (int i = 0; i < nombre; i++) {
            tensions.demande(demande(point[0], point[1], creeeLe));
        }
    }

    private static Demande demande(double latitude, double longitude, LocalDateTime creeeLe) {
        return Demande.builder()
            .id(UUID.randomUUID())
            .clientId(UUID.randomUUID())
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .latitude(latitude)
            .longitude(longitude)
            .statut(StatutDemande.OUVERTE)
            .createdAt(creeeLe)
            .updatedAt(creeeLe)
            .build();
    }
}

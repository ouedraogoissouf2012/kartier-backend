package com.kartier.application.service;

import com.kartier.application.fake.CacheHeatmapSansMemoire;
import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryActiviteQuartiers;
import com.kartier.application.fake.InMemoryActiviteQuartiers.Appel;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.GetHeatmapDemandesUseCase.Query;
import com.kartier.application.port.out.CacheHeatmapPort.Validite;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import com.kartier.domain.model.heatmap.QuartierCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.domain.model.heatmap.StatutSatisfaction;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Heatmap des demandes (#15) : réservée aux administrateurs actifs (vérifiés en base), servie par le cache de sa
 * période ; un calcul relève l'activité des quartiers sur la fenêtre glissante qui finit à l'instant donné par le cache.
 */
class GetHeatmapDemandesServiceTest {

    /** Instant de l'horloge, avec des nanosecondes : la fin de la fenêtre est tronquée à la microseconde. */
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_789);
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final QuartierCarte ANGRE = new QuartierCarte(
        UUID.fromString("40000000-0000-0000-0000-000000000001"), "Angré", "Abidjan", new GeoLocation(5.395, -3.989), 2.0);
    private static final QuartierCarte RIVIERA = new QuartierCarte(
        UUID.fromString("40000000-0000-0000-0000-000000000002"), "Riviera", "Abidjan", new GeoLocation(5.370, -3.965), 1.5);

    private InMemoryUserStore users;
    private InMemoryActiviteQuartiers activite;
    private HorlogeDeTest horloge;
    private CacheHeatmapSansMemoire cache;
    private GetHeatmapDemandesService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        activite = new InMemoryActiviteQuartiers();
        horloge = new HorlogeDeTest(T0);
        cache = new CacheHeatmapSansMemoire(horloge, Duration.ofHours(1));
        service = new GetHeatmapDemandesService(users, activite, cache, horloge);
    }

    @Test
    @DisplayName("7j : relevé sur [fin − 7 jours, fin], fin = instant du cache tronqué à la microseconde ; cellules du relevé")
    void heatmap() {
        activite.releve(new ActiviteQuartiers(List.of(
            new ActiviteQuartier(RIVIERA, Map.of(CategorieService.MENAGE, 1L), RepartitionNotes.AUCUNE),
            new ActiviteQuartier(ANGRE, Map.of(CategorieService.PLOMBERIE, 4L, CategorieService.CUISINE, 2L),
                new RepartitionNotes(0, 0, 1, 2, 3))),
            new DemandesHorsCarte(2, 1)));

        Heatmap heatmap = service.execute(new Query(ADMIN, PeriodeHeatmap.SEPT_JOURS));

        assertThat(activite.appels()).containsExactly(new Appel(FIN.minusDays(7), FIN));
        assertThat(cache.appels()).extracting(CacheHeatmapSansMemoire.Appel::periode).containsExactly(PeriodeHeatmap.SEPT_JOURS);
        assertThat(heatmap.periode()).isEqualTo(PeriodeHeatmap.SEPT_JOURS);
        assertThat(heatmap.debut()).isEqualTo(FIN.minusDays(7));
        assertThat(heatmap.calculeLe()).isEqualTo(FIN);
        assertThat(heatmap.valableJusqua()).isEqualTo(FIN.plusHours(1));
        assertThat(heatmap.horsCarte()).isEqualTo(new DemandesHorsCarte(2, 1));
        assertThat(heatmap.quartiers()).extracting(cellule -> cellule.quartier().nom()).containsExactly("Angré", "Riviera");
        assertThat(heatmap.quartiers().get(0).demandes()).isEqualTo(6);
        assertThat(heatmap.quartiers().get(0).categorieDominante()).isEqualTo(CategorieService.PLOMBERIE);
        assertThat(heatmap.quartiers().get(0).satisfaction().statut()).isEqualTo(StatutSatisfaction.CALCULE);
    }

    @ParameterizedTest
    @EnumSource(PeriodeHeatmap.class)
    @DisplayName("chaque période est sa propre clé de cache et sa propre fenêtre")
    void cleEtFenetreDeChaquePeriode(PeriodeHeatmap periode) {
        Heatmap heatmap = service.execute(new Query(ADMIN, periode));

        assertThat(cache.appels()).extracting(CacheHeatmapSansMemoire.Appel::periode).containsExactly(periode);
        assertThat(activite.appels()).containsExactly(new Appel(FIN.minus(periode.duree()), FIN));
        assertThat(heatmap.periode()).isEqualTo(periode);
    }

    @Test
    @DisplayName("la fenêtre suit l'instant donné par le cache, pas un instant lu ailleurs")
    void instantDuCache() {
        service.execute(new Query(ADMIN, PeriodeHeatmap.SEPT_JOURS));
        horloge.regler(T0.plusMinutes(90));
        Heatmap heatmap = service.execute(new Query(ADMIN, PeriodeHeatmap.TRENTE_JOURS));

        assertThat(cache.appels()).extracting(CacheHeatmapSansMemoire.Appel::validite).containsExactly(
            new Validite(T0.toInstant(ZoneOffset.UTC), T0.plusHours(1).toInstant(ZoneOffset.UTC)),
            new Validite(T0.plusMinutes(90).toInstant(ZoneOffset.UTC), T0.plusMinutes(150).toInstant(ZoneOffset.UTC)));
        assertThat(activite.appels()).containsExactly(
            new Appel(FIN.minusDays(7), FIN), new Appel(FIN.plusMinutes(90).minusDays(30), FIN.plusMinutes(90)));
        assertThat(heatmap.valableJusqua()).isEqualTo(FIN.plusMinutes(150));
    }

    @Test
    @DisplayName("heure locale du fuseau de l'horloge injectée, comme les dates écrites par Hibernate")
    void fuseauDeLHorloge() {
        Instant instant = Instant.parse("2026-07-01T08:00:00Z");
        Clock paris = Clock.fixed(instant, ZoneId.of("Europe/Paris"));
        InMemoryActiviteQuartiers releve = new InMemoryActiviteQuartiers();
        GetHeatmapDemandesService aParis = new GetHeatmapDemandesService(
            users, releve, new CacheHeatmapSansMemoire(paris, Duration.ofHours(1)), paris);

        Heatmap heatmap = aParis.execute(new Query(ADMIN, PeriodeHeatmap.SEPT_JOURS));

        LocalDateTime dixHeures = LocalDateTime.of(2026, 7, 1, 10, 0);
        assertThat(heatmap.calculeLe()).isEqualTo(dixHeures);
        assertThat(heatmap.valableJusqua()).isEqualTo(dixHeures.plusHours(1));
        assertThat(releve.appels()).containsExactly(new Appel(dixHeures.minusDays(7), dixHeures));
    }

    @Test
    @DisplayName("client, prestataire, administrateur désactivé ou compte inconnu : 403, ni cache ni lecture de l'activité")
    void reserveAuxAdministrateursActifs() {
        UUID desactive = UUID.fromString("adadadad-0000-0000-0000-000000000002");
        users.existe(Utilisateurs.admin(desactive).toBuilder().actif(false).build());

        for (UUID compte : new UUID[] {CLIENT, PRESTATAIRE, desactive, UUID.randomUUID()}) {
            assertThatThrownBy(() -> service.execute(new Query(compte, PeriodeHeatmap.SEPT_JOURS)))
                .isInstanceOf(AccesAnalyticsRefuseException.class)
                .hasMessage("Réservé aux administrateurs");
        }
        assertThat(cache.appels()).isEmpty();
        assertThat(activite.appels()).isEmpty();
    }

    @Test
    @DisplayName("requête incomplète : refusée à la construction")
    void requeteIncomplete() {
        assertThatThrownBy(() -> new Query(null, PeriodeHeatmap.SEPT_JOURS)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Query(ADMIN, null)).isInstanceOf(NullPointerException.class);
    }
}

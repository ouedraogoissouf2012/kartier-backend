package com.kartier.application.service;

import com.kartier.application.fake.CacheRetentionCohortesSansMemoire;
import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryEffectifsCohortes;
import com.kartier.application.fake.InMemoryEffectifsCohortes.Appel;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.GetRetentionCohortesUseCase.Query;
import com.kartier.application.port.out.CacheRetentionCohortesPort.Validite;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.exception.PlageCohortesInvalideException;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.cohorte.Cohorte;
import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.Retention;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import com.kartier.domain.model.cohorte.StatutRetention;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rétention des cohortes (#17) : réservée aux administrateurs actifs (vérifiés en base) ; la plage est résolue sur le mois
 * de l'horloge injectée, les inscrits de la plage sont relevés en un appel, puis la rétention est calculée à l'instant de
 * l'horloge, tronqué à la microseconde.
 */
class GetRetentionCohortesServiceTest {

    /** Instant de l'horloge, avec des nanosecondes : l'instant du calcul est tronqué à la microseconde. */
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_789);
    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");

    private InMemoryUserStore users;
    private InMemoryEffectifsCohortes effectifs;
    private HorlogeDeTest horloge;
    private CacheRetentionCohortesSansMemoire cache;
    private GetRetentionCohortesService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        effectifs = new InMemoryEffectifsCohortes();
        horloge = new HorlogeDeTest(T0);
        cache = new CacheRetentionCohortesSansMemoire(horloge, Duration.ofHours(1));
        service = new GetRetentionCohortesService(users, effectifs, cache, horloge);
    }

    @Test
    @DisplayName("sans plage : les 12 derniers mois, inscriptions lues sur [2026-01-01, 2027-01-01[, calcul à la microseconde")
    void parDefaut() {
        effectifs.releve(List.of(
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.CLIENT, 4, actifs(3, 2, 1)),
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.PRESTATAIRE, 1, actifs(1, 1, 1))));

        RetentionCohortes retention = service.execute(new Query(ADMIN, null, null));

        assertThat(effectifs.appels()).containsExactly(
            new Appel(LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2027, 1, 1, 0, 0)));
        assertThat(retention.plage()).isEqualTo(new PlageCohortes(YearMonth.of(2026, 1), YearMonth.of(2026, 12)));
        assertThat(retention.calculeLe()).isEqualTo(CALCULE_LE);
        assertThat(retention.valableJusqua()).isEqualTo(CALCULE_LE.plusHours(1));
        assertThat(cache.appels()).containsExactly(new CacheRetentionCohortesSansMemoire.Appel(retention.plage(),
            new Validite(T0.toInstant(ZoneOffset.UTC), T0.plusHours(1).toInstant(ZoneOffset.UTC))));
        assertThat(retention.cohortes()).hasSize(12);
        Cohorte aout = retention.cohortes().get(7);
        assertThat(aout.mois()).isEqualTo(YearMonth.of(2026, 8));
        assertThat(aout.ensemble().inscrits()).isEqualTo(5);
        assertThat(aout.ensemble().retention()).extracting(Retention::taux)
            .containsExactly(new BigDecimal("80.0"), new BigDecimal("60.0"), new BigDecimal("40.0"));
        assertThat(retention.cohortes().get(11).ensemble().retention()).extracting(Retention::statut)
            .containsOnly(StatutRetention.EN_COURS);
    }

    @Test
    @DisplayName("plage donnée : inscriptions lues du 1er jour de depuis au 1er jour du mois qui suit jusqua")
    void plageDonnee() {
        RetentionCohortes retention = service.execute(new Query(ADMIN, YearMonth.of(2025, 11), YearMonth.of(2026, 2)));

        assertThat(effectifs.appels()).containsExactly(
            new Appel(LocalDateTime.of(2025, 11, 1, 0, 0), LocalDateTime.of(2026, 3, 1, 0, 0)));
        assertThat(retention.cohortes()).extracting(Cohorte::mois).containsExactly(
            YearMonth.of(2025, 11), YearMonth.of(2025, 12), YearMonth.of(2026, 1), YearMonth.of(2026, 2));
    }

    @Test
    @DisplayName("l'instant du calcul est celui donné par le cache, à chaque calcul")
    void horlogeAChaqueAppel() {
        effectifs.releve(List.of(new EffectifsCohorte(YearMonth.of(2026, 10), UserRole.CLIENT, 2, actifs(1, 1, 0))));
        Query octobre = new Query(ADMIN, YearMonth.of(2026, 10), YearMonth.of(2026, 10));

        horloge.regler(LocalDateTime.of(2026, 11, 30, 23, 59, 59, 999_999_999));
        Retention avant = service.execute(octobre).cohortes().get(0).clients().retention(JalonRetention.J30);
        horloge.regler(LocalDateTime.of(2026, 12, 1, 0, 0));
        Retention apres = service.execute(octobre).cohortes().get(0).clients().retention(JalonRetention.J30);

        // J30 d'octobre : observable le 2026-12-01 à minuit.
        assertThat(avant.statut()).isEqualTo(StatutRetention.EN_COURS);
        assertThat(apres.statut()).isEqualTo(StatutRetention.MESUREE);
        assertThat(apres.taux()).isEqualTo(new BigDecimal("50.0"));
        assertThat(effectifs.appels()).hasSize(2);
    }

    @Test
    @DisplayName("heure locale du fuseau de l'horloge injectée : le mois en cours est celui de ce fuseau")
    void fuseauDeLHorloge() {
        // 2026-12-31 23:30 UTC : déjà le 1er janvier 2027 à Paris.
        Clock paris = Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneId.of("Europe/Paris"));
        InMemoryEffectifsCohortes releve = new InMemoryEffectifsCohortes();

        RetentionCohortes retention = new GetRetentionCohortesService(users, releve,
            new CacheRetentionCohortesSansMemoire(paris, Duration.ofHours(1)), paris).execute(new Query(ADMIN, null, null));

        assertThat(retention.calculeLe()).isEqualTo(LocalDateTime.of(2027, 1, 1, 0, 30));
        assertThat(retention.valableJusqua()).isEqualTo(LocalDateTime.of(2027, 1, 1, 1, 30));
        assertThat(retention.plage()).isEqualTo(new PlageCohortes(YearMonth.of(2026, 2), YearMonth.of(2027, 1)));
        assertThat(releve.appels()).containsExactly(
            new Appel(LocalDateTime.of(2026, 2, 1, 0, 0), LocalDateTime.of(2027, 2, 1, 0, 0)));
    }

    @Test
    @DisplayName("plage refusée (après le mois en cours, trop longue, à l'envers) : 400, ni cache ni lecture des inscrits")
    void plageRefusee() {
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, null, YearMonth.of(2027, 1))))
            .isInstanceOf(PlageCohortesInvalideException.class)
            .hasMessage("« jusqua » ne peut pas dépasser le mois en cours");
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, YearMonth.of(2024, 12), null)))
            .isInstanceOf(PlageCohortesInvalideException.class)
            .hasMessage("Au plus 24 mois de cohortes par requête");
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, YearMonth.of(2026, 5), YearMonth.of(2026, 4))))
            .isInstanceOf(PlageCohortesInvalideException.class)
            .hasMessage("« depuis » ne peut pas suivre « jusqua »");
        assertThat(cache.appels()).isEmpty();
        assertThat(effectifs.appels()).isEmpty();
    }

    @Test
    @DisplayName("client, prestataire, administrateur désactivé ou compte inconnu : 403 avant tout (cache compris), même pour une plage invalide")
    void reserveAuxAdministrateursActifs() {
        UUID desactive = UUID.fromString("adadadad-0000-0000-0000-000000000002");
        users.existe(Utilisateurs.admin(desactive).toBuilder().actif(false).build());

        for (UUID compte : new UUID[] {CLIENT, PRESTATAIRE, desactive, UUID.randomUUID()}) {
            assertThatThrownBy(() -> service.execute(new Query(compte, null, null)))
                .isInstanceOf(AccesAnalyticsRefuseException.class)
                .hasMessage("Réservé aux administrateurs");
            assertThatThrownBy(() -> service.execute(new Query(compte, null, YearMonth.of(2030, 1))))
                .isInstanceOf(AccesAnalyticsRefuseException.class);
        }
        assertThat(cache.appels()).isEmpty();
        assertThat(effectifs.appels()).isEmpty();
    }

    @Test
    @DisplayName("requête sans administrateur : refusée à la construction ; mois absents : valeurs par défaut")
    void requete() {
        assertThatThrownBy(() -> new Query(null, null, null)).isInstanceOf(NullPointerException.class);
        assertThat(new Query(ADMIN, null, null).depuis()).isNull();
    }

    private static Map<JalonRetention, Long> actifs(long j30, long j60, long j90) {
        return Map.of(JalonRetention.J30, j30, JalonRetention.J60, j60, JalonRetention.J90, j90);
    }
}

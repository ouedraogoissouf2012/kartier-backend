package com.kartier.infrastructure.cache;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.port.out.CacheRetentionCohortesPort.Validite;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cache en mémoire de la rétention des cohortes (#17) : une entrée par plage, au plus {@value
 * CacheRetentionCohortesMemoire#CAPACITE} (la moins récemment lue part d'abord), servie tant que l'horloge injectée est
 * dans [calculeLe, valableJusqua[ ; un seul calcul à la fois par instance, sans bloquer la lecture des entrées valables ;
 * rien de conservé d'un calcul en erreur.
 */
class CacheRetentionCohortesMemoireTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_789);
    private static final Duration UNE_HEURE = Duration.ofHours(1);
    private static final PlageCohortes ANNEE_2026 = new PlageCohortes(YearMonth.of(2026, 1), YearMonth.of(2026, 12));
    private static final PlageCohortes ANNEE_2025 = new PlageCohortes(YearMonth.of(2025, 1), YearMonth.of(2025, 12));

    private HorlogeDeTest horloge;
    private CacheRetentionCohortesMemoire cache;
    private List<Validite> calculs;

    @BeforeEach
    void setUp() {
        horloge = new HorlogeDeTest(T0);
        cache = new CacheRetentionCohortesMemoire(horloge, UNE_HEURE);
        calculs = Collections.synchronizedList(new ArrayList<>());
    }

    @Test
    @DisplayName("premier appel : calculé avec la validité [instant de l'horloge, instant + durée de vie[")
    void premierAppel() {
        RetentionCohortes retention = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        assertThat(calculs).containsExactly(new Validite(instant(T0), instant(T0.plusHours(1))));
        assertThat(retention.calculeLe()).isEqualTo(T0);
        assertThat(retention.valableJusqua()).isEqualTo(T0.plusHours(1));
    }

    @Test
    @DisplayName("jusqu'à l'échéance exclue : la même rétention, sans nouveau calcul ; à l'échéance exacte : recalculée")
    void echeance() {
        RetentionCohortes premiere = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        horloge.regler(T0.plusMinutes(30));
        assertThat(cache.obtenir(ANNEE_2026, calcul(ANNEE_2026))).isSameAs(premiere);
        horloge.regler(T0.plusHours(1).minusNanos(1));
        assertThat(cache.obtenir(ANNEE_2026, calcul(ANNEE_2026))).isSameAs(premiere);
        assertThat(calculs).hasSize(1);

        horloge.regler(T0.plusHours(1));
        RetentionCohortes seconde = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        assertThat(seconde).isNotSameAs(premiere);
        assertThat(seconde.calculeLe()).isEqualTo(T0.plusHours(1));
        assertThat(calculs).containsExactly(
            new Validite(instant(T0), instant(T0.plusHours(1))),
            new Validite(instant(T0.plusHours(1)), instant(T0.plusHours(2))));
    }

    @Test
    @DisplayName("une entrée par plage : 2026 en cache ne sert pas 2025, chacune calculée une seule fois")
    void unePlageUneEntree() {
        RetentionCohortes annee2026 = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));
        RetentionCohortes annee2025 = cache.obtenir(ANNEE_2025, calcul(ANNEE_2025));

        horloge.regler(T0.plusMinutes(10));
        assertThat(cache.obtenir(ANNEE_2026, calcul(ANNEE_2026))).isSameAs(annee2026);
        assertThat(cache.obtenir(ANNEE_2025, calcul(ANNEE_2025))).isSameAs(annee2025);
        assertThat(annee2025.plage()).isEqualTo(ANNEE_2025);
        assertThat(calculs).hasSize(2);
    }

    @Test
    @DisplayName("au plus " + CacheRetentionCohortesMemoire.CAPACITE + " plages : la moins récemment lue part la première")
    void capacite() {
        List<PlageCohortes> plages = new ArrayList<>();
        for (int i = 0; i < CacheRetentionCohortesMemoire.CAPACITE; i++) {
            plages.add(new PlageCohortes(YearMonth.of(2026, 1).minusMonths(i), YearMonth.of(2026, 1)));
        }
        List<RetentionCohortes> premieres = new ArrayList<>();
        for (PlageCohortes plage : plages) {
            premieres.add(cache.obtenir(plage, calcul(plage)));
        }
        // La première plage est relue : la moins récemment lue devient la deuxième.
        assertThat(cache.obtenir(plages.get(0), calcul(plages.get(0)))).isSameAs(premieres.get(0));
        PlageCohortes enTrop = new PlageCohortes(YearMonth.of(2026, 2), YearMonth.of(2026, 2));
        cache.obtenir(enTrop, calcul(enTrop));
        assertThat(calculs).hasSize(CacheRetentionCohortesMemoire.CAPACITE + 1);

        assertThat(cache.obtenir(plages.get(0), calcul(plages.get(0)))).isSameAs(premieres.get(0));
        assertThat(cache.obtenir(plages.get(2), calcul(plages.get(2)))).isSameAs(premieres.get(2));
        assertThat(calculs).hasSize(CacheRetentionCohortesMemoire.CAPACITE + 1);
        assertThat(cache.obtenir(plages.get(1), calcul(plages.get(1)))).isNotSameAs(premieres.get(1));
        assertThat(calculs).hasSize(CacheRetentionCohortesMemoire.CAPACITE + 2);
    }

    @Test
    @DisplayName("horloge reculée avant le calcul (réglage de l'heure système) : l'âge de l'entrée est inconnu, elle est recalculée")
    void horlogeReculee() {
        RetentionCohortes premiere = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        horloge.regler(T0.minusNanos(1));
        RetentionCohortes seconde = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        assertThat(seconde).isNotSameAs(premiere);
        assertThat(calculs).hasSize(2);
    }

    @Test
    @DisplayName("calcul en erreur : l'erreur remonte, rien n'est gardé, l'appel suivant recalcule")
    void calculEnErreur() {
        IllegalStateException panne = new IllegalStateException("base indisponible");

        assertThatThrownBy(() -> cache.obtenir(ANNEE_2026, validite -> {
            throw panne;
        })).isSameAs(panne);
        RetentionCohortes retention = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        assertThat(calculs).hasSize(1);
        assertThat(cache.obtenir(ANNEE_2026, calcul(ANNEE_2026))).isSameAs(retention);
    }

    @Test
    @DisplayName("calcul en erreur après expiration : l'entrée expirée n'est jamais resservie")
    void erreurApresExpiration() {
        cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));
        horloge.regler(T0.plusHours(2));

        assertThatThrownBy(() -> cache.obtenir(ANNEE_2026, validite -> {
            throw new IllegalStateException("base indisponible");
        })).isInstanceOf(IllegalStateException.class);
        RetentionCohortes fraiche = cache.obtenir(ANNEE_2026, calcul(ANNEE_2026));

        assertThat(fraiche.calculeLe()).isEqualTo(T0.plusHours(2));
    }

    @Test
    @DisplayName("calcul qui ne rend rien, ou la rétention d'une autre plage : refusé, rien n'est gardé")
    void calculIncoherent() {
        assertThatThrownBy(() -> cache.obtenir(ANNEE_2026, validite -> null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> cache.obtenir(ANNEE_2026, calcul(ANNEE_2025))).isInstanceOf(IllegalStateException.class);
        assertThat(calculs).hasSize(1);

        assertThat(cache.obtenir(ANNEE_2026, calcul(ANNEE_2026)).plage()).isEqualTo(ANNEE_2026);
        assertThat(calculs).hasSize(2);
    }

    @Test
    @DisplayName("plage ou calcul absent : refusé")
    void argumentsAbsents() {
        assertThatThrownBy(() -> cache.obtenir(null, calcul(ANNEE_2026))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> cache.obtenir(ANNEE_2026, null)).isInstanceOf(NullPointerException.class);
    }

    @Nested
    @DisplayName("concurrence")
    class Concurrence {

        private static final int APPELANTS = 8;

        @Test
        @DisplayName("8 appels simultanés sur une plage vide : un seul calcul ; les 7 autres l'attendent et reçoivent la même rétention")
        void unSeulCalculParPlage() throws Exception {
            AtomicInteger enCours = new AtomicInteger();
            AtomicInteger simultanesMax = new AtomicInteger();
            List<Thread> appelants = new ArrayList<>();
            Set<RetentionCohortes> recues = ConcurrentHashMap.newKeySet();
            List<Throwable> erreurs = Collections.synchronizedList(new ArrayList<>());
            CountDownLatch depart = new CountDownLatch(1);

            Function<Validite, RetentionCohortes> calculLent = validite -> {
                simultanesMax.accumulateAndGet(enCours.incrementAndGet(), Math::max);
                // Le calcul ne se termine qu'une fois tous les autres appelants bloqués en attente : un cache sans verrou
                // les aurait laissés calculer en même temps.
                attendreQueLesAutresAttendent(appelants);
                enCours.decrementAndGet();
                return calcul(ANNEE_2026).apply(validite);
            };
            for (int i = 0; i < APPELANTS; i++) {
                appelants.add(new Thread(() -> {
                    try {
                        depart.await();
                        recues.add(cache.obtenir(ANNEE_2026, calculLent));
                    } catch (Throwable erreur) {
                        erreurs.add(erreur);
                    }
                }, "appelant-" + i));
            }
            appelants.forEach(Thread::start);
            depart.countDown();
            for (Thread appelant : appelants) {
                appelant.join(TimeUnit.SECONDS.toMillis(20));
            }

            assertThat(erreurs).isEmpty();
            assertThat(calculs).hasSize(1);
            assertThat(simultanesMax).hasValue(1);
            assertThat(recues).hasSize(1);
        }

        @Test
        @DisplayName("un calcul à la fois par instance : celui d'une autre plage attend ; une entrée valable est servie sans attendre")
        void calculsSerialises() throws Exception {
            RetentionCohortes enCache = cache.obtenir(ANNEE_2025, calcul(ANNEE_2025));
            CountDownLatch premierCommence = new CountDownLatch(1);
            CountDownLatch libererPremier = new CountDownLatch(1);
            AtomicInteger enCours = new AtomicInteger();
            AtomicInteger simultanesMax = new AtomicInteger();
            PlageCohortes autre = new PlageCohortes(YearMonth.of(2026, 6), YearMonth.of(2026, 6));
            Thread premier = new Thread(() -> cache.obtenir(ANNEE_2026, validite -> {
                simultanesMax.accumulateAndGet(enCours.incrementAndGet(), Math::max);
                premierCommence.countDown();
                attendre(libererPremier);
                enCours.decrementAndGet();
                return calcul(ANNEE_2026).apply(validite);
            }));
            Thread second = new Thread(() -> cache.obtenir(autre, validite -> {
                simultanesMax.accumulateAndGet(enCours.incrementAndGet(), Math::max);
                enCours.decrementAndGet();
                return calcul(autre).apply(validite);
            }));
            premier.start();
            assertThat(premierCommence.await(10, TimeUnit.SECONDS)).isTrue();

            try {
                second.start();
                attendreQueLesAutresAttendent(List.of(second));
                assertThat(second.getState()).isEqualTo(Thread.State.WAITING);
                // Pendant le calcul en cours, une entrée valable est servie sans attendre.
                assertThat(cache.obtenir(ANNEE_2025, calcul(ANNEE_2025))).isSameAs(enCache);
            } finally {
                libererPremier.countDown();
                premier.join(TimeUnit.SECONDS.toMillis(10));
                second.join(TimeUnit.SECONDS.toMillis(10));
            }
            assertThat(simultanesMax).hasValue(1);
            assertThat(calculs).hasSize(3);
        }

        /** Attend (au plus 5 s) que chaque autre appelant soit bloqué ou terminé. */
        private void attendreQueLesAutresAttendent(List<Thread> appelants) {
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            for (Thread autre : appelants) {
                if (autre == Thread.currentThread()) {
                    continue;
                }
                while (autre.getState() != Thread.State.WAITING && autre.getState() != Thread.State.TERMINATED
                    && System.nanoTime() < limite) {
                    Thread.onSpinWait();
                }
            }
        }

        private void attendre(CountDownLatch verrou) {
            try {
                assertThat(verrou.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException interrompu) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrompu);
            }
        }
    }

    @Nested
    @DisplayName("durée de vie configurée")
    class DureeDeVie {

        @Test
        @DisplayName("valeur par défaut : une heure, comme la heatmap")
        void parDefaut() {
            assertThat(CacheRetentionCohortesMemoire.DUREE_DE_VIE_PAR_DEFAUT).isEqualTo(Duration.ofHours(1));
        }

        @ParameterizedTest
        @ValueSource(strings = {"PT1S", "PT20S", "PT1H", "PT24H"})
        @DisplayName("de 1 seconde à 24 heures : acceptée, et appliquée")
        void acceptee(String duree) {
            CacheRetentionCohortesMemoire configure = new CacheRetentionCohortesMemoire(horloge, Duration.parse(duree));

            RetentionCohortes retention = configure.obtenir(ANNEE_2026, calcul(ANNEE_2026));

            assertThat(retention.valableJusqua()).isEqualTo(T0.plus(Duration.parse(duree)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"PT0S", "-PT1H", "PT0.999S", "PT24H0.001S", "P2D"})
        @DisplayName("nulle, négative, sous la seconde ou au-delà de 24 heures : le démarrage est refusé")
        void refusee(String duree) {
            assertThatThrownBy(() -> new CacheRetentionCohortesMemoire(horloge, Duration.parse(duree)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("kartier.analytics.cohortes.duree-cache");
        }

        @Test
        @DisplayName("horloge ou durée absente : refusée")
        void absente() {
            assertThatThrownBy(() -> new CacheRetentionCohortesMemoire(null, UNE_HEURE)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new CacheRetentionCohortesMemoire(horloge, null)).isInstanceOf(NullPointerException.class);
        }
    }

    /** Calcul qui enregistre la validité reçue et rend une rétention sans inscrit de la plage, datée par cette validité. */
    private Function<Validite, RetentionCohortes> calcul(PlageCohortes plage) {
        return validite -> {
            calculs.add(validite);
            return RetentionCohortes.calculer(plage, LocalDateTime.ofInstant(validite.calculeLe(), ZoneOffset.UTC),
                LocalDateTime.ofInstant(validite.valableJusqua(), ZoneOffset.UTC), List.of());
        };
    }

    private static Instant instant(LocalDateTime heure) {
        return heure.toInstant(ZoneOffset.UTC);
    }
}

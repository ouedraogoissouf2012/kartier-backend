package com.kartier.infrastructure.cache;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.port.out.CacheHeatmapPort.Validite;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.LocalDateTime;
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
 * Cache en mémoire de la heatmap (#15) : une entrée par période (clé bornée), servie tant que l'horloge injectée est
 * dans [calculeLe, valableJusqua[, au plus un calcul à la fois par période, rien de conservé d'un calcul en erreur.
 */
class CacheHeatmapMemoireTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_789);
    private static final Duration UNE_HEURE = Duration.ofHours(1);

    private HorlogeDeTest horloge;
    private CacheHeatmapMemoire cache;
    private List<Validite> calculs;

    @BeforeEach
    void setUp() {
        horloge = new HorlogeDeTest(T0);
        cache = new CacheHeatmapMemoire(horloge, UNE_HEURE);
        calculs = Collections.synchronizedList(new ArrayList<>());
    }

    @Test
    @DisplayName("premier appel : calculé avec la validité [instant de l'horloge, instant + durée de vie[")
    void premierAppel() {
        Heatmap heatmap = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(calculs).containsExactly(new Validite(instant(T0), instant(T0.plusHours(1))));
        assertThat(heatmap.calculeLe()).isEqualTo(T0);
    }

    @Test
    @DisplayName("jusqu'à l'échéance exclue : la même heatmap, sans nouveau calcul ; à l'échéance exacte : recalculée")
    void echeance() {
        Heatmap premiere = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        horloge.regler(T0.plusMinutes(30));
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS))).isSameAs(premiere);
        horloge.regler(T0.plusHours(1).minusNanos(1));
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS))).isSameAs(premiere);
        assertThat(calculs).hasSize(1);

        horloge.regler(T0.plusHours(1));
        Heatmap seconde = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(seconde).isNotSameAs(premiere);
        assertThat(seconde.calculeLe()).isEqualTo(T0.plusHours(1));
        assertThat(calculs).containsExactly(
            new Validite(instant(T0), instant(T0.plusHours(1))),
            new Validite(instant(T0.plusHours(1)), instant(T0.plusHours(2))));
    }

    @Test
    @DisplayName("la nouvelle entrée a sa propre durée de vie, comptée depuis son calcul")
    void nouvelleDureeDeVie() {
        cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));
        horloge.regler(T0.plusMinutes(70));
        Heatmap seconde = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        horloge.regler(T0.plusMinutes(129));
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS))).isSameAs(seconde);
        assertThat(calculs).hasSize(2);
    }

    @Test
    @DisplayName("une entrée par période : 7j en cache ne sert ni 30j ni 90j, chacune calculée une seule fois")
    void unePeriodeUneEntree() {
        Heatmap septJours = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));
        Heatmap trenteJours = cache.obtenir(PeriodeHeatmap.TRENTE_JOURS, calcul(PeriodeHeatmap.TRENTE_JOURS));
        Heatmap quatreVingtDix = cache.obtenir(PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS, calcul(PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS));

        horloge.regler(T0.plusMinutes(10));
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS))).isSameAs(septJours);
        assertThat(cache.obtenir(PeriodeHeatmap.TRENTE_JOURS, calcul(PeriodeHeatmap.TRENTE_JOURS))).isSameAs(trenteJours);
        assertThat(cache.obtenir(PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS, calcul(PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS)))
            .isSameAs(quatreVingtDix);
        assertThat(List.of(septJours.periode(), trenteJours.periode(), quatreVingtDix.periode()))
            .containsExactly(PeriodeHeatmap.SEPT_JOURS, PeriodeHeatmap.TRENTE_JOURS, PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS);
        assertThat(calculs).hasSize(3);
    }

    @Test
    @DisplayName("horloge reculée avant le calcul (réglage de l'heure système) : l'âge de l'entrée est inconnu, elle est recalculée")
    void horlogeReculee() {
        Heatmap premiere = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        horloge.regler(T0.minusNanos(1));
        Heatmap seconde = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(seconde).isNotSameAs(premiere);
        assertThat(seconde.calculeLe()).isEqualTo(T0.minusNanos(1));
        assertThat(calculs).hasSize(2);
    }

    @Test
    @DisplayName("calcul en erreur : l'erreur remonte, rien n'est gardé, l'appel suivant recalcule")
    void calculEnErreur() {
        IllegalStateException panne = new IllegalStateException("base indisponible");

        assertThatThrownBy(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, validite -> {
            throw panne;
        })).isSameAs(panne);
        Heatmap heatmap = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(calculs).hasSize(1);
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS))).isSameAs(heatmap);
    }

    @Test
    @DisplayName("calcul en erreur après expiration : l'entrée expirée n'est jamais resservie")
    void erreurApresExpiration() {
        cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));
        horloge.regler(T0.plusHours(2));

        assertThatThrownBy(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, validite -> {
            throw new IllegalStateException("base indisponible");
        })).isInstanceOf(IllegalStateException.class);
        Heatmap fraiche = cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(fraiche.calculeLe()).isEqualTo(T0.plusHours(2));
    }

    @Test
    @DisplayName("calcul qui ne rend rien : refusé, rien n'est gardé")
    void calculVide() {
        assertThatThrownBy(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, validite -> null))
            .isInstanceOf(NullPointerException.class);
        cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

        assertThat(calculs).hasSize(1);
    }

    @Test
    @DisplayName("heatmap d'une autre période que la clé : refusée, rien n'est gardé")
    void mauvaisePeriode() {
        assertThatThrownBy(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.TRENTE_JOURS)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS)).periode())
            .isEqualTo(PeriodeHeatmap.SEPT_JOURS);
    }

    @Test
    @DisplayName("période ou calcul absent : refusé")
    void argumentsAbsents() {
        assertThatThrownBy(() -> cache.obtenir(null, calcul(PeriodeHeatmap.SEPT_JOURS))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, null)).isInstanceOf(NullPointerException.class);
    }

    @Nested
    @DisplayName("concurrence")
    class Concurrence {

        private static final int APPELANTS = 8;

        @Test
        @DisplayName("8 appels simultanés sur une période vide : un seul calcul ; les 7 autres l'attendent et reçoivent la même heatmap")
        void unSeulCalculParPeriode() throws Exception {
            AtomicInteger enCours = new AtomicInteger();
            AtomicInteger simultanesMax = new AtomicInteger();
            List<Thread> appelants = new ArrayList<>();
            Set<Heatmap> recues = ConcurrentHashMap.newKeySet();
            List<Throwable> erreurs = Collections.synchronizedList(new ArrayList<>());
            CountDownLatch depart = new CountDownLatch(1);

            Function<Validite, Heatmap> calculLent = validite -> {
                simultanesMax.accumulateAndGet(enCours.incrementAndGet(), Math::max);
                // Le calcul ne se termine qu'une fois tous les autres appelants bloqués en attente : un cache sans verrou
                // les aurait laissés calculer en même temps.
                attendreQueLesAutresAttendent(appelants);
                enCours.decrementAndGet();
                return calcul(PeriodeHeatmap.SEPT_JOURS).apply(validite);
            };
            for (int i = 0; i < APPELANTS; i++) {
                appelants.add(new Thread(() -> {
                    try {
                        depart.await();
                        recues.add(cache.obtenir(PeriodeHeatmap.SEPT_JOURS, calculLent));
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
        @DisplayName("périodes différentes : un calcul de 7j en cours ne bloque pas celui de 30j")
        void periodesIndependantes() throws Exception {
            CountDownLatch septJoursCommence = new CountDownLatch(1);
            CountDownLatch libererSeptJours = new CountDownLatch(1);
            Thread septJours = new Thread(() -> cache.obtenir(PeriodeHeatmap.SEPT_JOURS, validite -> {
                septJoursCommence.countDown();
                attendre(libererSeptJours);
                return calcul(PeriodeHeatmap.SEPT_JOURS).apply(validite);
            }));
            septJours.start();
            assertThat(septJoursCommence.await(10, TimeUnit.SECONDS)).isTrue();

            try {
                Heatmap trenteJours = cache.obtenir(PeriodeHeatmap.TRENTE_JOURS, calcul(PeriodeHeatmap.TRENTE_JOURS));
                assertThat(trenteJours.periode()).isEqualTo(PeriodeHeatmap.TRENTE_JOURS);
            } finally {
                libererSeptJours.countDown();
                septJours.join(TimeUnit.SECONDS.toMillis(10));
            }
            assertThat(calculs).hasSize(2);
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
        @DisplayName("valeur par défaut de l'issue : une heure")
        void parDefaut() {
            assertThat(CacheHeatmapMemoire.DUREE_DE_VIE_PAR_DEFAUT).isEqualTo(Duration.ofHours(1));
        }

        @ParameterizedTest
        @ValueSource(strings = {"PT1S", "PT20S", "PT1H", "PT24H"})
        @DisplayName("de 1 seconde à 24 heures : acceptée, et appliquée")
        void acceptee(String duree) {
            CacheHeatmapMemoire configure = new CacheHeatmapMemoire(horloge, Duration.parse(duree));

            Heatmap heatmap = configure.obtenir(PeriodeHeatmap.SEPT_JOURS, calcul(PeriodeHeatmap.SEPT_JOURS));

            assertThat(heatmap.valableJusqua()).isEqualTo(T0.plus(Duration.parse(duree)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"PT0S", "-PT1H", "PT0.999S", "PT24H0.001S", "P2D"})
        @DisplayName("nulle, négative, sous la seconde ou au-delà de 24 heures : le démarrage est refusé")
        void refusee(String duree) {
            assertThatThrownBy(() -> new CacheHeatmapMemoire(horloge, Duration.parse(duree)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("kartier.analytics.heatmap.duree-cache");
        }

        @Test
        @DisplayName("horloge ou durée absente : refusée")
        void absente() {
            assertThatThrownBy(() -> new CacheHeatmapMemoire(null, UNE_HEURE)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new CacheHeatmapMemoire(horloge, null)).isInstanceOf(NullPointerException.class);
        }
    }

    /** Calcul qui enregistre la validité reçue et rend une heatmap vide de la période, datée par cette validité. */
    private Function<Validite, Heatmap> calcul(PeriodeHeatmap periode) {
        return validite -> {
            calculs.add(validite);
            LocalDateTime calculeLe = LocalDateTime.ofInstant(validite.calculeLe(), ZoneOffset.UTC);
            LocalDateTime valableJusqua = LocalDateTime.ofInstant(validite.valableJusqua(), ZoneOffset.UTC);
            return Heatmap.calculer(periode, calculeLe, valableJusqua, ActiviteQuartiers.AUCUNE);
        };
    }

    private static java.time.Instant instant(LocalDateTime heure) {
        return heure.toInstant(ZoneOffset.UTC);
    }
}

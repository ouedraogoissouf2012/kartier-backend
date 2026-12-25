package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Formule du Trust Score (#6). Chaque valeur attendue est calculée à la main (fractions exactes) :
 * score = arrondi demi-supérieur de 100 × Σ(poids × valeur) / Σ(poids), sur les seules métriques disponibles.
 */
class CalculTrustScoreTest {

    private static final Mesure PARFAITE = new Mesure(1, 1, 10);
    private static final Mesure NULLE = new Mesure(0, 1, 10);

    @Nested
    @DisplayName("bornes et poids")
    class BornesEtPoids {

        @Test
        @DisplayName("les cinq métriques au maximum : 100, couverture 100 %")
        void toutParfait() {
            TrustScore score = CalculTrustScore.calculer(toutes(PARFAITE));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.CALCULE);
            assertThat(score.score()).isEqualTo(100);
            assertThat(score.couverture()).isEqualTo(100);
        }

        @Test
        @DisplayName("les cinq métriques au minimum : 0 (calculé, pas « non calculé »)")
        void toutNul() {
            TrustScore score = CalculTrustScore.calculer(toutes(NULLE));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.CALCULE);
            assertThat(score.score()).isZero();
            assertThat(score.couverture()).isEqualTo(100);
        }

        @ParameterizedTest(name = "seule {0} au maximum : {1}")
        @CsvSource({
            "NOTE,          30",
            "COMPLETION,    25",
            "TEMPS_REPONSE, 15",
            "VERIFICATION,  15",
            "LITIGES,       15",
        })
        @DisplayName("toutes disponibles, une seule au maximum : le score vaut exactement son poids")
        void chaqueMetriquePeseSonPoids(MetriqueTrustScore seule, int scoreAttendu) {
            Map<MetriqueTrustScore, Mesure> mesures = toutes(NULLE);
            mesures.put(seule, PARFAITE);

            assertThat(CalculTrustScore.calculer(mesures).score()).isEqualTo(scoreAttendu);
        }
    }

    @Nested
    @DisplayName("métriques sans source : poids redistribué")
    class Redistribution {

        @Test
        @DisplayName("situation actuelle (note, complétion, vérification) : 100 × (30×13/16 + 25×4/5 + 15×1) / 70 = 84,82 → 85")
        void situationActuelle() {
            TrustScore score = CalculTrustScore.calculer(mesures(
                NOTE, new Mesure(13, 16, 4),
                COMPLETION, new Mesure(4, 5, 5),
                VERIFICATION, new Mesure(1, 1, 1)));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.CALCULE);
            assertThat(score.score()).isEqualTo(85);
            assertThat(score.couverture()).isEqualTo(70);
            assertThat(score.metriques()).containsExactly(
                ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4),
                ResultatMetrique.disponible(COMPLETION, new BigDecimal("80.0"), 5),
                ResultatMetrique.indisponible(TEMPS_REPONSE),
                ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
                ResultatMetrique.indisponible(LITIGES));
        }

        @Test
        @DisplayName("même historique sans vérification : 100 × (30×13/16 + 25×4/5) / 70 = 63,39 → 63")
        void situationActuelleNonVerifie() {
            TrustScore score = CalculTrustScore.calculer(mesures(
                NOTE, new Mesure(13, 16, 4),
                COMPLETION, new Mesure(4, 5, 5),
                VERIFICATION, new Mesure(0, 1, 1)));

            assertThat(score.score()).isEqualTo(63);
            assertThat(score.couverture()).isEqualTo(70);
        }

        @Test
        @DisplayName("une métrique absente n'est pas un zéro : note et complétion au maximum donnent 100, pas 55")
        void absenteNEstPasZero() {
            TrustScore score = CalculTrustScore.calculer(mesures(NOTE, PARFAITE, COMPLETION, PARFAITE));

            assertThat(score.score()).isEqualTo(100);
            assertThat(score.couverture()).isEqualTo(55);
        }

        @Test
        @DisplayName("les poids restants gardent leurs proportions : note 1 et complétion 0 donnent 100 × 30 / 55 = 54,5 → 55")
        void proportionsConservees() {
            TrustScore score = CalculTrustScore.calculer(mesures(NOTE, PARFAITE, COMPLETION, NULLE));

            assertThat(score.score()).isEqualTo(55);
        }

        @Test
        @DisplayName("une seule métrique d'activité suffit : complétion seule au maximum, 100 sur 25 % de couverture")
        void uneSeuleMetriqueDActivite() {
            TrustScore score = CalculTrustScore.calculer(mesures(COMPLETION, new Mesure(1, 1, 3)));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.CALCULE);
            assertThat(score.score()).isEqualTo(100);
            assertThat(score.couverture()).isEqualTo(25);
        }

        @Test
        @DisplayName("une métrique sans source est « indisponible » : ni valeur, ni observations")
        void indisponible() {
            TrustScore score = CalculTrustScore.calculer(mesures(NOTE, PARFAITE));

            assertThat(score.resultatDe(LITIGES)).isEqualTo(ResultatMetrique.indisponible(LITIGES));
            assertThat(score.resultatDe(LITIGES).valeur()).isNull();
            assertThat(score.resultatDe(LITIGES).observations()).isNull();
        }
    }

    @Nested
    @DisplayName("seuil de " + CalculTrustScore.OBSERVATIONS_MINIMALES + " observations pour une métrique d'activité")
    class Seuil {

        @ParameterizedTest(name = "{0} sur 2 observations : insuffisante, écartée du calcul")
        @EnumSource(value = MetriqueTrustScore.class, names = {"NOTE", "COMPLETION", "TEMPS_REPONSE", "LITIGES"})
        @DisplayName("sous le seuil, la métrique est « insuffisante » et ne pèse pas")
        void sousLeSeuil(MetriqueTrustScore metrique) {
            TrustScore score = CalculTrustScore.calculer(mesures(metrique, new Mesure(0, 1, 2), autreQue(metrique), PARFAITE));

            assertThat(score.resultatDe(metrique)).isEqualTo(ResultatMetrique.insuffisant(metrique, 2));
            assertThat(score.score()).isEqualTo(100);
            assertThat(score.couverture()).isEqualTo(autreQue(metrique).poids());
        }

        @ParameterizedTest(name = "{0} sur 3 observations : disponible, comptée")
        @EnumSource(value = MetriqueTrustScore.class, names = {"NOTE", "COMPLETION", "TEMPS_REPONSE", "LITIGES"})
        @DisplayName("au seuil, la métrique est disponible et pèse")
        void auSeuil(MetriqueTrustScore metrique) {
            TrustScore score = CalculTrustScore.calculer(mesures(metrique, new Mesure(0, 1, 3), autreQue(metrique), PARFAITE));

            assertThat(score.resultatDe(metrique)).isEqualTo(ResultatMetrique.disponible(metrique, new BigDecimal("0.0"), 3));
            assertThat(score.score()).isLessThan(100);
            assertThat(score.couverture()).isEqualTo(metrique.poids() + autreQue(metrique).poids());
        }

        @Test
        @DisplayName("la vérification est un fait, pas une statistique : une seule observation suffit")
        void verificationSansSeuil() {
            TrustScore score = CalculTrustScore.calculer(mesures(COMPLETION, new Mesure(1, 1, 3), VERIFICATION, new Mesure(0, 1, 1)));

            assertThat(score.resultatDe(VERIFICATION)).isEqualTo(ResultatMetrique.disponible(VERIFICATION, new BigDecimal("0.0"), 1));
            assertThat(score.couverture()).isEqualTo(40);
        }
    }

    @Nested
    @DisplayName("sans historique : non calculé, ni pénalisé ni favorisé")
    class NonCalcule {

        @Test
        @DisplayName("aucune mesure : non calculé, toutes les métriques indisponibles")
        void aucuneMesure() {
            TrustScore score = CalculTrustScore.calculer(Map.of());

            assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
            assertThat(score.score()).isNull();
            assertThat(score.couverture()).isZero();
            assertThat(score.metriques()).allSatisfy(r -> assertThat(r.statut()).isEqualTo(StatutMetrique.INDISPONIBLE));
        }

        @Test
        @DisplayName("vérifié mais sans activité : non calculé (et non 100)")
        void verifieSeul() {
            TrustScore score = CalculTrustScore.calculer(mesures(VERIFICATION, Mesure.verification(true)));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
            assertThat(score.score()).isNull();
            assertThat(score.couverture()).isZero();
            assertThat(score.resultatDe(VERIFICATION))
                .isEqualTo(ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1));
        }

        @Test
        @DisplayName("non vérifié et sans activité : non calculé (et non 0)")
        void nonVerifieSeul() {
            TrustScore score = CalculTrustScore.calculer(mesures(VERIFICATION, Mesure.verification(false)));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
            assertThat(score.score()).isNull();
        }

        @Test
        @DisplayName("activité sous le seuil partout : non calculé, chaque métrique dit combien d'observations elle a")
        void activiteInsuffisante() {
            TrustScore score = CalculTrustScore.calculer(mesures(
                NOTE, new Mesure(1, 1, 2),
                COMPLETION, Mesure.sansObservation(),
                VERIFICATION, Mesure.verification(true)));

            assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
            assertThat(score.score()).isNull();
            assertThat(score.couverture()).isZero();
            assertThat(score.metriques()).containsExactly(
                ResultatMetrique.insuffisant(NOTE, 2),
                ResultatMetrique.insuffisant(COMPLETION, 0),
                ResultatMetrique.indisponible(TEMPS_REPONSE),
                ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
                ResultatMetrique.indisponible(LITIGES));
        }
    }

    @Nested
    @DisplayName("arrondis")
    class Arrondis {

        @Test
        @DisplayName("exactement à la moitié : arrondi au-dessus (100 × 25 / 40 = 62,5 → 63)")
        void moitieVersLeHaut() {
            TrustScore score = CalculTrustScore.calculer(mesures(COMPLETION, new Mesure(1, 1, 3), VERIFICATION, new Mesure(0, 1, 1)));

            assertThat(score.score()).isEqualTo(63);
        }

        @Test
        @DisplayName("sous la moitié : arrondi au-dessous (100 × (25×3/4 + 15) / 40 = 84,375 → 84)")
        void sousLaMoitie() {
            TrustScore score = CalculTrustScore.calculer(mesures(COMPLETION, new Mesure(3, 4, 4), VERIFICATION, new Mesure(1, 1, 1)));

            assertThat(score.score()).isEqualTo(84);
        }

        @Test
        @DisplayName("calcul exact : 30×1/18 + 25×1/3 + 15×1/30 = 10,5 exactement → 11 (en double : 10,4999… → 10)")
        void calculExactSansVirguleFlottante() {
            TrustScore score = CalculTrustScore.calculer(mesures(
                NOTE, new Mesure(1, 18, 9),
                COMPLETION, new Mesure(1, 3, 3),
                TEMPS_REPONSE, new Mesure(1, 30, 30),
                VERIFICATION, new Mesure(0, 1, 1),
                LITIGES, new Mesure(0, 1, 3)));

            assertThat(score.score()).isEqualTo(11);
        }

        @ParameterizedTest(name = "{0}/{1} → {2}")
        @CsvSource({
            "1,  3,  33.3",
            "2,  3,  66.7",
            "13, 16, 81.3",
            "1,  8,  12.5",
            "1,  16, 6.3",
            "4,  5,  80.0",
        })
        @DisplayName("la valeur affichée d'une métrique est en pourcentage, au dixième, demi-supérieur")
        void valeurAuDixieme(long numerateur, long denominateur, String attendue) {
            TrustScore score = CalculTrustScore.calculer(mesures(COMPLETION, new Mesure(numerateur, denominateur, 16)));

            assertThat(score.resultatDe(COMPLETION).valeur()).isEqualTo(new BigDecimal(attendue));
        }
    }

    /**
     * Critère de #6 « chaque combinaison de métriques » : les 31 sous-ensembles non vides de métriques
     * disponibles. Oracle indépendant, en entiers : avec une seule métrique m au maximum et les autres du
     * sous-ensemble S à 0, score = arrondi demi-supérieur de 100 × poids(m) / Σ poids(S).
     */
    @Nested
    @DisplayName("chaque combinaison de métriques disponibles")
    class Combinaisons {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.kartier.domain.model.trustscore.CalculTrustScoreTest#sousEnsembles")
        @DisplayName("toutes au maximum : 100 s'il y a une métrique d'activité, sinon non calculé ; couverture = somme des poids")
        void toutesAuMaximum(Set<MetriqueTrustScore> disponibles) {
            TrustScore score = CalculTrustScore.calculer(sur(disponibles, m -> PARFAITE));

            boolean activite = disponibles.stream().anyMatch(MetriqueTrustScore::estComportementale);
            assertThat(score.statut()).isEqualTo(activite ? StatutTrustScore.CALCULE : StatutTrustScore.NON_CALCULE);
            assertThat(score.score()).isEqualTo(activite ? Integer.valueOf(100) : null);
            assertThat(score.couverture()).isEqualTo(activite ? poids(disponibles) : 0);
            for (MetriqueTrustScore metrique : MetriqueTrustScore.values()) {
                assertThat(score.resultatDe(metrique).statut())
                    .isEqualTo(disponibles.contains(metrique) ? StatutMetrique.DISPONIBLE : StatutMetrique.INDISPONIBLE);
            }
        }

        @ParameterizedTest(name = "{0}, seule {1} au maximum")
        @MethodSource("com.kartier.domain.model.trustscore.CalculTrustScoreTest#sousEnsemblesEtMetrique")
        @DisplayName("une seule au maximum, les autres à 0 : son poids rapporté aux poids disponibles")
        void uneSeuleAuMaximum(Set<MetriqueTrustScore> disponibles, MetriqueTrustScore seule) {
            TrustScore score = CalculTrustScore.calculer(sur(disponibles, m -> m == seule ? PARFAITE : NULLE));

            if (disponibles.stream().noneMatch(MetriqueTrustScore::estComportementale)) {
                assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
                return;
            }
            int total = poids(disponibles);
            int attendu = (200 * seule.poids() + total) / (2 * total);
            assertThat(score.score()).isEqualTo(attendu);
        }

        private static Map<MetriqueTrustScore, Mesure> sur(Set<MetriqueTrustScore> disponibles,
                                                          Function<MetriqueTrustScore, Mesure> mesure) {
            Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
            disponibles.forEach(m -> mesures.put(m, mesure.apply(m)));
            return mesures;
        }

        private static int poids(Set<MetriqueTrustScore> metriques) {
            return metriques.stream().mapToInt(MetriqueTrustScore::poids).sum();
        }
    }

    static Stream<Arguments> sousEnsembles() {
        return tousLesSousEnsemblesNonVides().stream().map(Arguments::of);
    }

    static Stream<Arguments> sousEnsemblesEtMetrique() {
        return tousLesSousEnsemblesNonVides().stream()
            .flatMap(sousEnsemble -> sousEnsemble.stream().map(m -> Arguments.of(sousEnsemble, m)));
    }

    private static List<Set<MetriqueTrustScore>> tousLesSousEnsemblesNonVides() {
        MetriqueTrustScore[] toutes = MetriqueTrustScore.values();
        List<Set<MetriqueTrustScore>> sousEnsembles = new ArrayList<>();
        for (int masque = 1; masque < (1 << toutes.length); masque++) {
            Set<MetriqueTrustScore> sousEnsemble = EnumSet.noneOf(MetriqueTrustScore.class);
            for (int i = 0; i < toutes.length; i++) {
                if ((masque & (1 << i)) != 0) {
                    sousEnsemble.add(toutes[i]);
                }
            }
            sousEnsembles.add(sousEnsemble);
        }
        return sousEnsembles;
    }

    @Nested
    @DisplayName("forme du résultat")
    class Forme {

        @Test
        @DisplayName("les métriques sont rendues dans l'ordre de la formule, quel que soit l'ordre des mesures")
        void ordreStable() {
            Map<MetriqueTrustScore, Mesure> desordre = new LinkedHashMap<>();
            desordre.put(VERIFICATION, Mesure.verification(true));
            desordre.put(COMPLETION, new Mesure(4, 5, 5));
            desordre.put(NOTE, new Mesure(13, 16, 4));

            assertThat(CalculTrustScore.calculer(desordre).metriques())
                .extracting(ResultatMetrique::metrique)
                .containsExactly(NOTE, COMPLETION, TEMPS_REPONSE, VERIFICATION, LITIGES);
            assertThat(CalculTrustScore.calculer(desordre).score()).isEqualTo(85);
        }

        @Test
        @DisplayName("fonction pure : mêmes mesures, même résultat")
        void deterministe() {
            Map<MetriqueTrustScore, Mesure> mesures = mesures(NOTE, new Mesure(13, 16, 4), COMPLETION, new Mesure(4, 5, 5));

            assertThat(CalculTrustScore.calculer(mesures)).isEqualTo(CalculTrustScore.calculer(Map.copyOf(mesures)));
        }

        @Test
        @DisplayName("sans mesures : erreur de programmation, refusée")
        void mesuresNull() {
            assertThatThrownBy(() -> CalculTrustScore.calculer(null)).isInstanceOf(NullPointerException.class);
        }
    }

    private static Map<MetriqueTrustScore, Mesure> toutes(Mesure mesure) {
        Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
        for (MetriqueTrustScore metrique : MetriqueTrustScore.values()) {
            mesures.put(metrique, mesure);
        }
        return mesures;
    }

    private static Map<MetriqueTrustScore, Mesure> mesures(Object... metriquesEtMesures) {
        Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
        for (int i = 0; i < metriquesEtMesures.length; i += 2) {
            mesures.put((MetriqueTrustScore) metriquesEtMesures[i], (Mesure) metriquesEtMesures[i + 1]);
        }
        return mesures;
    }

    /** Une autre métrique d'activité, pour qu'un score existe quand la métrique étudiée est écartée. */
    private static MetriqueTrustScore autreQue(MetriqueTrustScore metrique) {
        return metrique == NOTE ? COMPLETION : NOTE;
    }
}

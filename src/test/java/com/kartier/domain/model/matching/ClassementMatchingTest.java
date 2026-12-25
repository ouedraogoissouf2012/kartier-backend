package com.kartier.domain.model.matching;

import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.trustscore.TrustScore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.kartier.domain.model.matching.CalculMatchingScoreTest.calcule;
import static com.kartier.domain.model.matching.CalculMatchingScoreTest.nonCalcule;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ordre des résultats de recherche (#13) : score publié décroissant ; à score égal, le plus proche d'abord ; à distance
 * égale, l'identifiant du service dans l'ordre lexicographique de sa forme textuelle. L'ordre ne dépend que des champs
 * publiés, jamais de l'ordre d'arrivée.
 */
class ClassementMatchingTest {

    private static final RayonRecherche CINQ_KM = new RayonRecherche(5.0);

    @Test
    @DisplayName("du meilleur score au moins bon, même quand le meilleur est plus loin")
    void parScoreDecroissant() {
        ServiceClasse procheMalNote = classe("10000000-0000-0000-0000-000000000001", 0.2, calcule(10), 0, 0);
        ServiceClasse loinExcellent = classe("10000000-0000-0000-0000-000000000002", 3.0, calcule(100), 0, 2);
        ServiceClasse moyen = classe("10000000-0000-0000-0000-000000000003", 1.0, calcule(60), 1, 0);

        List<ServiceClasse> classes = ClassementMatching.classer(List.of(procheMalNote, loinExcellent, moyen));

        // proche mal noté : 35 × 0,96 + 2,5 + 20 = 56,1 ; loin excellent : 35 × 0,4 + 25 + 20 + 20 × 2/3 = 72,3 ;
        // moyen : 35 × 0,8 + 15 + 10 = 53,0
        assertThat(classes).extracting(c -> c.score().score())
            .containsExactly(new BigDecimal("72.3"), new BigDecimal("56.1"), new BigDecimal("53.0"));
        assertThat(classes).containsExactly(loinExcellent, procheMalNote, moyen);
    }

    @Test
    @DisplayName("à score publié égal, le plus proche d'abord, même si son score exact est un peu plus bas")
    void egaliteDeScoreParDistance() {
        // proche : 0,5 km → 35 × 0,9 + 25 × 0,86 + 20 = 73,000 exactement
        ServiceClasse proche = classe("90000000-0000-0000-0000-000000000001", 0.5, calcule(86), 0, 0);
        // loin : 0,995 km → 35 × 0,801 + 25 + 20 = 73,035, publié 73,0 lui aussi
        ServiceClasse loin = classe("10000000-0000-0000-0000-000000000001", 0.995, calcule(100), 0, 0);
        assertThat(proche.score().score()).isEqualTo(loin.score().score()).isEqualTo(new BigDecimal("73.0"));

        assertThat(ClassementMatching.classer(List.of(loin, proche))).containsExactly(proche, loin);
        assertThat(ClassementMatching.classer(List.of(proche, loin))).containsExactly(proche, loin);
    }

    @Test
    @DisplayName("à score et distance égaux, l'identifiant dans l'ordre de sa forme textuelle (« 1… » avant « 9… »)")
    void egaliteParIdentifiantTextuel() {
        // UUID.compareTo compare des long signés : il placerait 9… (bit de poids fort à 1, donc négatif) avant 1….
        ServiceClasse neuf = classe("90000000-0000-0000-0000-000000000000", 1.0, nonCalcule(), 0, 0);
        ServiceClasse un = classe("10000000-0000-0000-0000-000000000000", 1.0, nonCalcule(), 0, 0);
        ServiceClasse a = classe("a0000000-0000-0000-0000-000000000000", 1.0, nonCalcule(), 0, 0);
        assertThat(UUID.fromString("90000000-0000-0000-0000-000000000000"))
            .isLessThan(UUID.fromString("10000000-0000-0000-0000-000000000000"));

        assertThat(ClassementMatching.classer(List.of(a, neuf, un))).containsExactly(un, neuf, a);
    }

    @Test
    @DisplayName("même ordre quel que soit l'ordre d'arrivée des candidats (50 mélanges)")
    void independantDeLOrdreDArrivee() {
        List<ServiceClasse> candidats = new ArrayList<>();
        // Beaucoup d'égalités de score et de distance, pour exercer chaque départage.
        for (int i = 0; i < 12; i++) {
            candidats.add(classe(String.format("%08x-0000-0000-0000-000000000000", 0x10000000L * (i % 16)), (i % 3) * 0.5,
                i % 2 == 0 ? nonCalcule() : calcule(50), 0, 0));
        }
        List<ServiceClasse> reference = ClassementMatching.classer(candidats);

        Random hasard = new Random(13);
        for (int essai = 0; essai < 50; essai++) {
            List<ServiceClasse> melanges = new ArrayList<>(candidats);
            Collections.shuffle(melanges, hasard);
            assertThat(ClassementMatching.classer(melanges)).containsExactlyElementsOf(reference);
        }
        assertThat(reference).isSortedAccordingTo(ClassementMatching.ORDRE);
    }

    @Test
    @DisplayName("au plus 50 résultats : les 50 meilleurs scores, pas les 50 premiers arrivés")
    void auPlusCinquante() {
        List<ServiceClasse> candidats = IntStream.range(0, 60)
            .mapToObj(i -> classe(String.format("%08d-0000-0000-0000-000000000000", i), 0.0, calcule(i), 0, 0))
            .toList();

        List<ServiceClasse> classes = ClassementMatching.classer(candidats);

        assertThat(ClassementMatching.RESULTATS_MAX).isEqualTo(50);
        assertThat(classes).hasSize(50);
        assertThat(classes.get(0)).isSameAs(candidats.get(59));
        assertThat(classes.get(49)).isSameAs(candidats.get(10));
    }

    @Test
    @DisplayName("aucun candidat : aucun résultat")
    void vide() {
        assertThat(ClassementMatching.classer(List.of())).isEmpty();
    }

    @Test
    @DisplayName("un service classé porte le score calculé sur ses critères, et sa distance publiée est celle notée")
    void coherence() {
        CriteresMatching criteres = new CriteresMatching(1.0, CINQ_KM, calcule(60), 1, 0);
        ServiceClasse classe = ServiceClasse.noter(service("10000000-0000-0000-0000-000000000001", 1.0), criteres);

        assertThat(classe.score()).isEqualTo(CalculMatchingScore.calculer(criteres));
        assertThat(classe.criteres()).isSameAs(criteres);

        assertThatThrownBy(() -> ServiceClasse.noter(service("10000000-0000-0000-0000-000000000001", 2.0), criteres))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServiceClasse.noter(ServiceOffert.builder().distanceKm(1.0).build(), criteres))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static ServiceClasse classe(String id, double distanceKm, TrustScore trust, long enCours, long collaborations) {
        return ServiceClasse.noter(service(id, distanceKm), new CriteresMatching(distanceKm, CINQ_KM, trust, enCours, collaborations));
    }

    private static ServiceOffert service(String id, double distanceKm) {
        return ServiceOffert.builder()
            .id(UUID.fromString(id))
            .prestataireId(UUID.randomUUID())
            .titre("Service " + id)
            .disponible(true)
            .distanceKm(distanceKm)
            .build();
    }
}

package com.kartier.infrastructure.persistence.repository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garde de structure sur les lectures d'évaluations reçues (#7) : profil public et Trust Score ne voient que les
 * notes révélées. Les tests des adapters vérifient qu'ils appellent ces requêtes avec l'instant de lecture ; ce test
 * vérifie que chaque requête filtre bien sur cet instant, et qu'aucune lecture non filtrée n'existe à côté.
 *
 * <p>Il ne remplace pas un test d'intégration sur PostgreSQL réel : la requête est vérifiée à l'exécution par le
 * scénario de bout en bout de la PR, et le sera par un test {@code *IT} dès que l'outillage Testcontainers (#49)
 * sera dans main.
 */
class EvaluationJpaRepositoryRequetesTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"findReveleesRecues", "noteMoyenneRevelee", "compterReveleesRecues", "cumulerNotesRecues"})
    @DisplayName("chaque lecture des évaluations reçues ne retient que celles révélées à l'instant de lecture")
    void filtreSurLaRevelation(String nom) {
        String jpql = requete(nom);

        assertThat(jpql).contains("FROM EvaluationEntity e WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant");
    }

    @Test
    @DisplayName("lecture par lot de la recherche classée (#13) : même filtre de révélation, groupée par évalué")
    void lotFiltreSurLaRevelation() {
        String jpql = requete("cumulerNotesRecuesParLot");

        assertThat(jpql).contains("FROM EvaluationEntity e WHERE e.evalueId IN :evalueIds AND e.revealedAt <= :instant");
        assertThat(jpql).endsWith("GROUP BY e.evalueId");
    }

    @Test
    @DisplayName("les évaluations du profil sont triées de la plus récente à la plus ancienne")
    void tri() {
        assertThat(requete("findReveleesRecues")).endsWith("ORDER BY e.createdAt DESC");
    }

    @Test
    @DisplayName("aucune lecture dérivée des évaluations reçues, qui échapperait au filtre de révélation")
    void aucuneLectureNonFiltree() {
        List<String> derivees = Arrays.stream(EvaluationJpaRepository.class.getDeclaredMethods())
            .filter(methode -> methode.getAnnotation(Query.class) == null)
            .map(Method::getName)
            .filter(nom -> nom.contains("Evalue") && !nom.contains("Evaluateur"))
            .toList();

        assertThat(derivees).isEmpty();
    }

    private static String requete(String nom) {
        Method methode = Arrays.stream(EvaluationJpaRepository.class.getDeclaredMethods())
            .filter(m -> m.getName().equals(nom))
            .findFirst()
            .orElseThrow(() -> new AssertionError("requête absente : " + nom));
        Query query = methode.getAnnotation(Query.class);
        assertThat(query).as("@Query sur %s", nom).isNotNull();
        return query.value().replaceAll("\\s+", " ").strip();
    }
}

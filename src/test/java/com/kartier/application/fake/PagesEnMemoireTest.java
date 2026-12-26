package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le substitut de pagination tient le contrat des requêtes réelles (#32) : sinon les tests des services qui s'appuient sur
 * lui ne prouveraient rien.
 */
class PagesEnMemoireTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 26, 10, 0);

    /** Identifiants dans l'ordre de PostgreSQL ; l'ordre signé de {@link UUID#compareTo} placerait {@code ff…} en tête. */
    private static final UUID PETIT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID MOYEN = UUID.fromString("7fffffff-ffff-ffff-ffff-ffffffffffff");
    private static final UUID GRAND = UUID.fromString("ffffffff-0000-0000-0000-000000000000");

    private record Ligne(String nom, LocalDateTime date, UUID id) {
    }

    @Test
    @DisplayName("identifiants comparés comme PostgreSQL : non signés, octet par octet")
    void ordreDesUuid() {
        assertThat(PagesEnMemoire.ORDRE_UUID_POSTGRESQL.compare(MOYEN, GRAND)).isNegative();
        assertThat(MOYEN.compareTo(GRAND)).as("l'ordre signé de Java, qui diffère").isPositive();
        assertThat(PagesEnMemoire.ORDRE_UUID_POSTGRESQL.compare(PETIT, MOYEN)).isNegative();
        assertThat(PagesEnMemoire.ORDRE_UUID_POSTGRESQL.compare(GRAND, GRAND)).isZero();
        assertThat(PagesEnMemoire.ORDRE_UUID_POSTGRESQL.compare(
            UUID.fromString("00000000-0000-0001-8000-000000000000"),
            UUID.fromString("00000000-0000-0001-7fff-ffffffffffff"))).as("partie basse non signée aussi").isPositive();
    }

    @Test
    @DisplayName("décroissant : la plus récente d'abord, l'identifiant le plus grand d'abord à date égale ; pages sans doublon ni oubli")
    void decroissantParPages() {
        List<Ligne> lignes = List.of(
            new Ligne("ancienne", T.minusDays(1), GRAND),
            new Ligne("egale-petit", T, PETIT),
            new Ligne("egale-grand", T, GRAND),
            new Ligne("egale-moyen", T, MOYEN),
            new Ligne("recente", T.plusDays(1), PETIT));

        List<String> lus = new ArrayList<>();
        Pagination pagination = new Pagination(2, null);
        List<Integer> tailles = new ArrayList<>();
        while (true) {
            Tranche<Ligne> page = PagesEnMemoire.page(lignes, Ligne::date, Ligne::id, Sens.DECROISSANT, pagination);
            page.elements().forEach(l -> lus.add(l.nom()));
            tailles.add(page.elements().size());
            if (page.curseurSuivant().isEmpty()) {
                break;
            }
            pagination = new Pagination(2, page.suivant());
        }

        assertThat(lus).containsExactly("recente", "egale-grand", "egale-moyen", "egale-petit", "ancienne");
        assertThat(tailles).containsExactly(2, 2, 1);
    }

    @Test
    @DisplayName("croissant : la plus ancienne d'abord, le curseur désigne le dernier élément rendu")
    void croissant() {
        List<Ligne> lignes = List.of(new Ligne("b", T, GRAND), new Ligne("a", T, MOYEN), new Ligne("c", T.plusHours(1), PETIT));

        Tranche<Ligne> premiere = PagesEnMemoire.page(lignes, Ligne::date, Ligne::id, Sens.CROISSANT, new Pagination(2, null));
        Tranche<Ligne> suivante = PagesEnMemoire.page(lignes, Ligne::date, Ligne::id, Sens.CROISSANT,
            new Pagination(2, premiere.suivant()));

        assertThat(premiere.elements()).extracting(Ligne::nom).containsExactly("a", "b");
        assertThat(premiere.suivant()).isEqualTo(new Curseur(T, GRAND));
        assertThat(suivante.elements()).extracting(Ligne::nom).containsExactly("c");
        assertThat(suivante.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("exactement « taille » éléments : dernière page, sans curseur")
    void pleineSansSuite() {
        List<Ligne> lignes = List.of(new Ligne("a", T, PETIT), new Ligne("b", T, MOYEN));

        Tranche<Ligne> page = PagesEnMemoire.page(lignes, Ligne::date, Ligne::id, Sens.DECROISSANT, new Pagination(2, null));

        assertThat(page.elements()).hasSize(2);
        assertThat(page.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("date absente : refusée, comme la base refuserait la ligne")
    void dateAbsente() {
        List<Ligne> lignes = List.of(new Ligne("a", null, PETIT), new Ligne("b", T, MOYEN));
        Pagination premiere = Pagination.premiere();

        assertThatThrownBy(() -> PagesEnMemoire.page(lignes, Ligne::date, Ligne::id, Sens.DECROISSANT, premiere))
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("NOT NULL");
    }
}

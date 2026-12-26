package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Page formée des lignes d'une requête bornée à {@code taille + 1} (#32, ADR 0013) : la ligne de plus n'est jamais rendue,
 * elle signale seule qu'une page suit ; le curseur désigne la dernière ligne <b>rendue</b>.
 */
class TranchesTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 26, 10, 0);

    private record Ligne(int rang, UUID id) {
        Curseur position() {
            return new Curseur(T.minusMinutes(rang), id);
        }
    }

    @Test
    @DisplayName("limite : la taille de la page plus une ligne")
    void limite() {
        assertThat(Tranches.limite(new Pagination(1, null))).isEqualTo(Limit.of(2));
        assertThat(Tranches.limite(Pagination.premiere())).isEqualTo(Limit.of(51));
        assertThat(Tranches.limite(new Pagination(100, null))).isEqualTo(Limit.of(101));
    }

    @Test
    @DisplayName("aucune ligne : page vide, dernière")
    void aucune() {
        Tranche<Integer> page = Tranches.de(List.<Ligne>of(), new Pagination(3, null), Ligne::position, Ligne::rang);

        assertThat(page.elements()).isEmpty();
        assertThat(page.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("moins de « taille » lignes : toutes rendues, dernière page")
    void moinsQueLaTaille() {
        Tranche<Integer> page = Tranches.de(lignes(2), new Pagination(3, null), Ligne::position, Ligne::rang);

        assertThat(page.elements()).containsExactly(1, 2);
        assertThat(page.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("exactement « taille » lignes : toutes rendues, dernière page (aucune ligne de plus n'a été lue)")
    void exactementLaTaille() {
        Tranche<Integer> page = Tranches.de(lignes(3), new Pagination(3, null), Ligne::position, Ligne::rang);

        assertThat(page.elements()).containsExactly(1, 2, 3);
        assertThat(page.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("« taille » + 1 lignes : « taille » rendues, curseur de la dernière RENDUE (pas de la ligne de plus)")
    void uneDePlus() {
        List<Ligne> lues = lignes(4);

        Tranche<Integer> page = Tranches.de(lues, new Pagination(3, null), Ligne::position, Ligne::rang);

        assertThat(page.elements()).containsExactly(1, 2, 3);
        assertThat(page.suivant()).isEqualTo(lues.get(2).position());
    }

    @Test
    @DisplayName("page d'un seul élément suivie d'une autre : curseur de cet élément")
    void tailleUn() {
        List<Ligne> lues = lignes(2);

        Tranche<Integer> page = Tranches.de(lues, new Pagination(1, null), Ligne::position, Ligne::rang);

        assertThat(page.elements()).containsExactly(1);
        assertThat(page.suivant()).isEqualTo(lues.get(0).position());
    }

    @Test
    @DisplayName("plus de « taille » + 1 lignes : la requête n'était pas bornée, erreur interne plutôt qu'une page fausse")
    void requeteNonBornee() {
        List<Ligne> lues = lignes(5);
        Pagination pagination = new Pagination(3, null);

        assertThatThrownBy(() -> Tranches.de(lues, pagination, Ligne::position, Ligne::rang))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("non bornée");
    }

    private static List<Ligne> lignes(int nombre) {
        return IntStream.rangeClosed(1, nombre).mapToObj(rang -> new Ligne(rang, UUID.randomUUID())).toList();
    }
}

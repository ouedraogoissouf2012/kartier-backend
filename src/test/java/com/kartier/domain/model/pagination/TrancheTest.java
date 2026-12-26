package com.kartier.domain.model.pagination;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Page d'une liste (#32, ADR 0013) : ses éléments et, s'il en reste après eux, le curseur de la page suivante.
 */
class TrancheTest {

    private static final Curseur CURSEUR = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 0), UUID.randomUUID());

    @Test
    @DisplayName("dernière page : ses éléments, pas de curseur")
    void derniere() {
        Tranche<String> tranche = Tranche.derniere(List.of("a", "b"));

        assertThat(tranche.elements()).containsExactly("a", "b");
        assertThat(tranche.suivant()).isNull();
        assertThat(tranche.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("page suivie d'une autre : le curseur de la suivante")
    void suivie() {
        Tranche<String> tranche = new Tranche<>(List.of("a"), CURSEUR);

        assertThat(tranche.curseurSuivant()).contains(CURSEUR);
    }

    @Test
    @DisplayName("liste vide : dernière page sans élément")
    void vide() {
        assertThat(Tranche.derniere(List.of()).elements()).isEmpty();
        assertThat(Tranche.derniere(List.of()).curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("une page vide ne peut pas annoncer de suite : le curseur désigne son dernier élément")
    void pageVideSansSuite() {
        List<String> aucun = List.of();

        assertThatThrownBy(() -> new Tranche<>(aucun, CURSEUR)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("les éléments sont copiés : modifier la liste d'origine ne change pas la page")
    void copieDefensive() {
        List<String> origine = new ArrayList<>(List.of("a"));
        Tranche<String> tranche = Tranche.derniere(origine);

        origine.add("b");

        assertThat(tranche.elements()).containsExactly("a");
        assertThatThrownBy(() -> tranche.elements().add("c")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("transformation : chaque élément transformé, dans l'ordre, même curseur")
    void transformation() {
        Tranche<Integer> longueurs = new Tranche<>(List.of("a", "bbb"), CURSEUR).map(String::length);

        assertThat(longueurs.elements()).containsExactly(1, 3);
        assertThat(longueurs.curseurSuivant()).contains(CURSEUR);
    }

    @Test
    @DisplayName("ordre inversé : mêmes éléments à rebours, même curseur (historique des messages)")
    void inversee() {
        Tranche<String> tranche = new Tranche<>(List.of("c", "b", "a"), CURSEUR).inversee();

        assertThat(tranche.elements()).containsExactly("a", "b", "c");
        assertThat(tranche.curseurSuivant()).contains(CURSEUR);
        assertThat(Tranche.derniere(List.of("b", "a")).inversee().curseurSuivant()).isEmpty();
    }
}

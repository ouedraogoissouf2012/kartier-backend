package com.kartier.domain.model.pagination;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.PaginationInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Demande de lecture d'une liste (#32, ADR 0013) : une taille de 1 à {@value Pagination#TAILLE_MAX}
 * ({@value Pagination#TAILLE_PAR_DEFAUT} si le client n'en donne pas) et, après la première page, le curseur rendu par la
 * page précédente.
 */
class PaginationTest {

    private static final Curseur CURSEUR = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 15, 30, 123_456_000),
        UUID.fromString("3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f"));

    @Test
    @DisplayName("bornes du contrat : 50 par défaut, 100 au plus")
    void bornesDuContrat() {
        assertThat(Pagination.TAILLE_PAR_DEFAUT).isEqualTo(50);
        assertThat(Pagination.TAILLE_MAX).isEqualTo(100);
    }

    @Test
    @DisplayName("rien de donné (anciens clients) : première page de 50")
    void parDefaut() {
        assertThat(Pagination.de(null, null)).isEqualTo(new Pagination(50, null));
        assertThat(Pagination.premiere()).isEqualTo(new Pagination(50, null));
        assertThat(Pagination.premiere().curseur()).isEmpty();
    }

    @Test
    @DisplayName("taille donnée, sans curseur : première page de cette taille")
    void tailleDonnee() {
        assertThat(Pagination.de(20, null)).isEqualTo(new Pagination(20, null));
    }

    @ParameterizedTest(name = "taille {0}")
    @ValueSource(ints = {1, 2, 99, 100})
    @DisplayName("tailles acceptées, bornes comprises")
    void taillesAcceptees(int taille) {
        assertThat(Pagination.de(taille, null).taille()).isEqualTo(taille);
    }

    @ParameterizedTest(name = "taille {0}")
    @ValueSource(ints = {0, -1, 101, Integer.MIN_VALUE, Integer.MAX_VALUE})
    @DisplayName("taille hors de [1, 100] : 400 PAGINATION_INVALIDE, qui donne les bornes sans renvoyer la valeur reçue")
    void taillesRefusees(int taille) {
        assertThatThrownBy(() -> Pagination.de(taille, null))
            .isInstanceOf(PaginationInvalideException.class)
            .hasMessage("« taille » doit être un entier de 1 à 100 (par défaut 50)")
            .satisfies(e -> assertThat(((PaginationInvalideException) e).getCode()).isEqualTo(CodeRefus.PAGINATION_INVALIDE));
        assertThatThrownBy(() -> new Pagination(taille, CURSEUR)).isInstanceOf(PaginationInvalideException.class);
    }

    @Test
    @DisplayName("curseur donné : la page qui suit sa position, taille par défaut si absente")
    void curseurDonne() {
        Pagination suivante = Pagination.de(null, CURSEUR.ecrire());

        assertThat(suivante).isEqualTo(new Pagination(50, CURSEUR));
        assertThat(suivante.curseur()).contains(CURSEUR);
        assertThat(Pagination.de(10, CURSEUR.ecrire())).isEqualTo(new Pagination(10, CURSEUR));
    }

    @Test
    @DisplayName("curseur illisible : 400, même avec une taille valide ; curseur vide : refusé, pas lu comme absent")
    void curseurIllisible() {
        assertThatThrownBy(() -> Pagination.de(10, "abc")).isInstanceOf(PaginationInvalideException.class);
        assertThatThrownBy(() -> Pagination.de(null, "")).isInstanceOf(PaginationInvalideException.class);
    }

    @Test
    @DisplayName("la taille est contrôlée même quand le curseur est illisible : les deux sont refusés par le même code")
    void tailleEtCurseurInvalides() {
        assertThatThrownBy(() -> Pagination.de(0, "abc"))
            .isInstanceOf(PaginationInvalideException.class)
            .satisfies(e -> assertThat(((PaginationInvalideException) e).getCode()).isEqualTo(CodeRefus.PAGINATION_INVALIDE));
    }
}

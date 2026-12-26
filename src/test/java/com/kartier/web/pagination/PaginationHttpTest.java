package com.kartier.web.pagination;

import com.kartier.domain.exception.PaginationInvalideException;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Contrat HTTP des listes paginées (#32, ADR 0013). */
class PaginationHttpTest {

    private static final Curseur CURSEUR = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 0), UUID.randomUUID());

    @Nested
    @DisplayName("réponse")
    class Reponse {

        @Test
        @DisplayName("page suivie : 200, les éléments dans le corps, le curseur écrit dans X-Curseur-Suivant")
        void suivie() {
            ResponseEntity<List<String>> reponse = PaginationHttp.reponse(new Tranche<>(List.of("a", "b"), CURSEUR));

            assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(reponse.getBody()).containsExactly("a", "b");
            assertThat(reponse.getHeaders().get("X-Curseur-Suivant")).containsExactly(CURSEUR.ecrire());
        }

        @Test
        @DisplayName("dernière page : 200, les éléments, aucun en-tête de pagination")
        void derniere() {
            ResponseEntity<List<String>> reponse = PaginationHttp.reponse(Tranche.derniere(List.of("a")));

            assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(reponse.getBody()).containsExactly("a");
            assertThat(reponse.getHeaders().containsKey("X-Curseur-Suivant")).isFalse();
        }

        @Test
        @DisplayName("liste vide : 200 et un tableau vide, jamais 204 ni null (les clients lisent un tableau)")
        void vide() {
            ResponseEntity<List<String>> reponse = PaginationHttp.reponse(Tranche.derniere(List.of()));

            assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(reponse.getBody()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("historique des messages : anciens paramètres page et size")
    class Historique {

        @Test
        @DisplayName("rien : première page de 50 ; page=0&size=50 (le mobile) : la même")
        void parDefaut() {
            assertThat(PaginationHttp.historique(null, null, null, null)).isEqualTo(Pagination.premiere());
            assertThat(PaginationHttp.historique(null, null, 0, 50)).isEqualTo(Pagination.premiere());
        }

        @Test
        @DisplayName("size seul : synonyme de taille ; égal à taille : accepté ; taille seule : retenue")
        void synonyme() {
            assertThat(PaginationHttp.historique(null, null, null, 20)).isEqualTo(new Pagination(20, null));
            assertThat(PaginationHttp.historique(20, null, null, 20)).isEqualTo(new Pagination(20, null));
            assertThat(PaginationHttp.historique(20, null, null, null)).isEqualTo(new Pagination(20, null));
        }

        @Test
        @DisplayName("curseur transmis, page 0 comprise")
        void curseur() {
            assertThat(PaginationHttp.historique(10, CURSEUR.ecrire(), 0, null)).isEqualTo(new Pagination(10, CURSEUR));
        }

        @Test
        @DisplayName("page autre que 0 : refusée (un décalage n'a plus de sens), négative comprise")
        void pageRefusee() {
            for (int page : new int[] {1, 2, -1, Integer.MAX_VALUE}) {
                assertThatThrownBy(() -> PaginationHttp.historique(null, null, page, null))
                    .isInstanceOf(PaginationInvalideException.class)
                    .hasMessageContaining("« page »");
            }
        }

        @Test
        @DisplayName("size et taille différents : refusé plutôt que d'en choisir un en silence")
        void taillesContradictoires() {
            assertThatThrownBy(() -> PaginationHttp.historique(20, null, null, 30))
                .isInstanceOf(PaginationInvalideException.class)
                .hasMessageContaining("« size » et « taille »");
        }

        @Test
        @DisplayName("size hors bornes : le même refus que taille")
        void sizeHorsBornes() {
            assertThatThrownBy(() -> PaginationHttp.historique(null, null, null, 500))
                .isInstanceOf(PaginationInvalideException.class)
                .hasMessageContaining("« taille »");
        }
    }

    @Test
    @DisplayName("descriptions publiées : bornes et en-tête tirés des constantes du contrat")
    void descriptions() {
        assertThat(PaginationHttp.DESCRIPTION_TAILLE).contains("de 1 à 100").contains("50 par défaut");
        assertThat(PaginationHttp.DESCRIPTION_CURSEUR).contains("X-Curseur-Suivant");
    }
}

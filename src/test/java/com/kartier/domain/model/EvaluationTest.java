package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationTest {

    private static final LocalDateTime REVELATION = LocalDateTime.of(2026, 12, 23, 10, 0);

    @Nested
    @DisplayName("estRevelee(instant) : visible de l'autre partie et du public à partir de revealedAt inclus (#7)")
    class EstRevelee {

        @Test
        @DisplayName("une seconde avant la révélation : cachée")
        void avant() {
            assertThat(evaluation().estRevelee(REVELATION.minusSeconds(1))).isFalse();
        }

        @Test
        @DisplayName("à l'instant de la révélation : visible")
        void aLInstant() {
            assertThat(evaluation().estRevelee(REVELATION)).isTrue();
        }

        @Test
        @DisplayName("après la révélation : visible")
        void apres() {
            assertThat(evaluation().estRevelee(REVELATION.plusDays(30))).isTrue();
        }

        @Test
        @DisplayName("sans date de révélation : jamais visible")
        void sansDate() {
            Evaluation sansDate = evaluation().toBuilder().revealedAt(null).build();

            assertThat(sansDate.estRevelee(LocalDateTime.MAX)).isFalse();
        }
    }

    @Nested
    @DisplayName("toBuilder()")
    class ToBuilder {

        @Test
        @DisplayName("recopie chacun des champs de l'évaluation")
        void recopieTousLesChamps() throws IllegalAccessException {
            Evaluation originale = evaluation();

            Evaluation copie = originale.toBuilder().build();

            assertThat(copie).isNotSameAs(originale);
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(copie)).as("champ %s", champ.getName()).isEqualTo(champ.get(originale));
            }
        }

        /** Garde : un champ laissé à sa valeur par défaut masquerait un oubli dans toBuilder(). */
        @Test
        @DisplayName("le jeu de test renseigne chaque champ d'Evaluation avec une valeur différente du défaut")
        void leJeuDeTestRenseigneChaqueChamp() throws IllegalAccessException {
            Evaluation originale = evaluation();

            assertThat(champsDInstance()).isNotEmpty();
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(originale))
                    .as("champ %s non renseigné dans le jeu de test", champ.getName())
                    .isNotNull()
                    .isNotEqualTo(Array.get(Array.newInstance(champ.getType(), 1), 0));
            }
        }
    }

    private static List<Field> champsDInstance() {
        return Arrays.stream(Evaluation.class.getDeclaredFields())
            .filter(champ -> !Modifier.isStatic(champ.getModifiers()))
            .peek(champ -> champ.setAccessible(true))
            .toList();
    }

    private static Evaluation evaluation() {
        return Evaluation.builder()
            .id(UUID.fromString("eeeeeeee-0000-0000-0000-000000000001"))
            .demandeId(UUID.fromString("dddddddd-0000-0000-0000-000000000001"))
            .evaluateurId(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"))
            .evaluateurNom("Awa Cliente")
            .evalueId(UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002"))
            .note(4)
            .commentaire("Travail soigné")
            .createdAt(LocalDateTime.of(2026, 12, 20, 9, 0))
            .revealedAt(REVELATION)
            .build();
    }
}

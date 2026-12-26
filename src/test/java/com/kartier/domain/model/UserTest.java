package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {

    @Test
    @DisplayName("toBuilder() recopie chacun des champs de l'utilisateur")
    void toBuilderRecopieTousLesChamps() throws IllegalAccessException {
        User original = utilisateurDontChaqueChampEstRenseigne();

        User copie = original.toBuilder().build();

        assertThat(copie).isNotSameAs(original);
        for (Field champ : champsDInstance()) {
            assertThat(champ.get(copie)).as("champ %s", champ.getName()).isEqualTo(champ.get(original));
        }
    }

    /**
     * Garde du test précédent : un champ laissé à sa valeur par défaut (null, false, 0) serait égal
     * dans l'original et dans la copie même si {@code toBuilder()} l'oubliait. Tout champ ajouté
     * à {@link User} doit donc être renseigné ici, sinon ce test échoue.
     */
    @Test
    @DisplayName("le jeu de test renseigne chaque champ de User avec une valeur différente du défaut")
    void leJeuDeTestRenseigneChaqueChamp() throws IllegalAccessException {
        User original = utilisateurDontChaqueChampEstRenseigne();

        assertThat(champsDInstance()).isNotEmpty();
        for (Field champ : champsDInstance()) {
            assertThat(champ.get(original))
                .as("champ %s non renseigné dans le jeu de test", champ.getName())
                .isNotNull()
                .isNotEqualTo(valeurParDefaut(champ.getType()));
        }
    }

    @Test
    @DisplayName("modifier la copie ne modifie pas l'original")
    void laCopieEstIndependante() {
        User original = utilisateurDontChaqueChampEstRenseigne();

        User copie = original.toBuilder().verifie(false).actif(false).nom("Autre nom").build();

        assertThat(copie.isVerifie()).isFalse();
        assertThat(copie.isActif()).isFalse();
        assertThat(copie.getNom()).isEqualTo("Autre nom");
        assertThat(original.isVerifie()).isTrue();
        assertThat(original.isActif()).isTrue();
        assertThat(original.getNom()).isEqualTo("Yao Kouassi");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(UserRole.class)
    @DisplayName("isClient, isPrestataire, isAdmin : chacun n'est vrai que pour son rôle (#24)")
    void chaqueRoleSeReconnaitSeul(UserRole role) {
        User user = utilisateurDontChaqueChampEstRenseigne().toBuilder().role(role).build();

        assertThat(user.isClient()).isEqualTo(role == UserRole.CLIENT);
        assertThat(user.isPrestataire()).isEqualTo(role == UserRole.PRESTATAIRE);
        assertThat(user.isAdmin()).isEqualTo(role == UserRole.ADMIN);
    }

    @Test
    @DisplayName("sans rôle : ni client, ni prestataire, ni administrateur")
    void sansRole() {
        User user = utilisateurDontChaqueChampEstRenseigne().toBuilder().role(null).build();

        assertThat(user.isClient()).isFalse();
        assertThat(user.isPrestataire()).isFalse();
        assertThat(user.isAdmin()).isFalse();
    }

    private static User utilisateurDontChaqueChampEstRenseigne() {
        return User.builder()
            .id(UUID.fromString("11111111-1111-1111-1111-111111111111"))
            .nom("Yao Kouassi")
            .email("yao@example.test")
            .telephone("0701020304")
            .password("$2a$10$empreinte")
            .role(UserRole.PRESTATAIRE)
            .photoUrl("https://cdn.example.test/yao.jpg")
            .quartierId(UUID.fromString("22222222-2222-2222-2222-222222222222"))
            .actif(true)
            .verifie(true)
            .createdAt(LocalDateTime.of(2026, 1, 15, 9, 30))
            .updatedAt(LocalDateTime.of(2026, 6, 1, 18, 0))
            .build();
    }

    private static List<Field> champsDInstance() {
        return Arrays.stream(User.class.getDeclaredFields())
            .filter(champ -> !Modifier.isStatic(champ.getModifiers()))
            .filter(champ -> !champ.isSynthetic())
            .peek(champ -> champ.setAccessible(true))
            .toList();
    }

    /** null pour un objet, false / 0 pour un type primitif. */
    private static Object valeurParDefaut(Class<?> type) {
        return Array.get(Array.newInstance(type, 1), 0);
    }
}

package com.kartier.domain.model;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un jeton n'ouvre une session que s'il décrit encore le compte : actif, même rôle, même version des jetons (#29). */
class EtatCompteTest {

    private static final int VERSION = 4;

    @ParameterizedTest(name = "{0}")
    @EnumSource(UserRole.class)
    @DisplayName("compte actif, jeton du même rôle et de la même version : admis")
    void jetonAJourAdmis(UserRole role) {
        assertThatCode(() -> new EtatCompte(true, role, VERSION).admettre(role, VERSION)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("version 0 (compte jamais basculé) : un jeton de version 0 est admis")
    void versionZero() {
        assertThatCode(() -> new EtatCompte(true, UserRole.CLIENT, 0).admettre(UserRole.CLIENT, 0)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "rôle du jeton {0}, version du jeton {1}")
    @MethodSource("jetonsQuiNeDecriventPlusLeCompte")
    @DisplayName("jeton d'une autre version, d'un autre rôle, ou sans l'une ou l'autre : session révoquée (401)")
    void jetonPerimeRevoque(UserRole roleDuJeton, Integer versionDuJeton) {
        EtatCompte compte = new EtatCompte(true, UserRole.PRESTATAIRE, VERSION);

        assertThatThrownBy(() -> compte.admettre(roleDuJeton, versionDuJeton))
            .isInstanceOf(SessionRevoqueeException.class)
            .extracting("code").isEqualTo(CodeRefus.SESSION_REVOQUEE);
    }

    static Stream<Arguments> jetonsQuiNeDecriventPlusLeCompte() {
        return Stream.of(
            Arguments.of(UserRole.PRESTATAIRE, VERSION - 1),
            Arguments.of(UserRole.PRESTATAIRE, VERSION + 1),
            Arguments.of(UserRole.PRESTATAIRE, 0),
            Arguments.of(UserRole.PRESTATAIRE, null),
            Arguments.of(UserRole.CLIENT, VERSION),
            Arguments.of(UserRole.ADMIN, VERSION),
            Arguments.of(null, VERSION),
            Arguments.of(null, null));
    }

    @ParameterizedTest(name = "rôle du jeton {0}, version du jeton {1}")
    @MethodSource("tousLesJetons")
    @DisplayName("compte désactivé : refusé avec COMPTE_DESACTIVE (403), quel que soit le jeton, même périmé")
    void compteDesactiveRefuseAvantTout(UserRole roleDuJeton, Integer versionDuJeton) {
        EtatCompte compte = new EtatCompte(false, UserRole.PRESTATAIRE, VERSION);

        assertThatThrownBy(() -> compte.admettre(roleDuJeton, versionDuJeton))
            .isInstanceOf(CompteDesactiveException.class)
            .extracting("code").isEqualTo(CodeRefus.COMPTE_DESACTIVE);
    }

    static Stream<Arguments> tousLesJetons() {
        return Stream.concat(Stream.of(Arguments.of(UserRole.PRESTATAIRE, VERSION)), jetonsQuiNeDecriventPlusLeCompte());
    }

    @Test
    @DisplayName("refus des jetons antérieurs : COMPTE_DESACTIVE si le compte est désactivé, SESSION_REVOQUEE s'il est actif")
    void refusDesJetonsAnterieurs() {
        assertThat(new EtatCompte(false, UserRole.CLIENT, VERSION).refusDesJetonsAnterieurs())
            .isInstanceOf(CompteDesactiveException.class);
        assertThat(new EtatCompte(true, UserRole.CLIENT, VERSION).refusDesJetonsAnterieurs())
            .isInstanceOf(SessionRevoqueeException.class);
    }

    @Test
    @DisplayName("invariants : un rôle, une version positive ou nulle")
    void invariants() {
        assertThatThrownBy(() -> new EtatCompte(true, null, 0)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new EtatCompte(true, UserRole.CLIENT, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}

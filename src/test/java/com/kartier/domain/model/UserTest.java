package com.kartier.domain.model;

import com.kartier.domain.exception.SessionRevoqueeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    private static final UUID AUTRE_QUARTIER = UUID.fromString("33333333-3333-3333-3333-333333333333");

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

    /**
     * Chaque méthode métier, jouée sur les quatre états du compte (actif × vérifié) : le résultat est l'original aux
     * seuls champs visés près, et ces champs portent exactement la valeur attendue (oracle construit indépendamment,
     * par {@code toBuilder()}). Un statut remis à sa valeur par défaut ne passe donc pas inaperçu (#26).
     */
    @ParameterizedTest(name = "{0} (actif={3}, vérifié={4})")
    @MethodSource("modificationsDansChaqueEtat")
    @DisplayName("chaque modification ne change que les champs qu'elle vise, avec la valeur attendue (#26)")
    void chaqueModificationNeChangeQueSesChamps(String modification, UnaryOperator<User> appliquer,
                                               UnaryOperator<User> oracle, boolean actif, boolean verifie,
                                               String[] champsVises) {
        User original = compte(actif, verifie);

        User resultat = appliquer.apply(original);

        assertThat(resultat).isNotSameAs(original);
        assertThat(resultat).usingRecursiveComparison().ignoringFields(champsVises).isEqualTo(compte(actif, verifie));
        assertThat(resultat).usingRecursiveComparison().isEqualTo(oracle.apply(compte(actif, verifie)));
        assertThat(original).as("l'original n'est jamais modifié").usingRecursiveComparison().isEqualTo(compte(actif, verifie));
    }

    static Stream<Arguments> modificationsDansChaqueEtat() {
        List<Arguments> modifications = List.of(
            modification("modifierProfil, tous les champs",
                u -> u.modifierProfil("Autre nom", "0102030405", "https://cdn.example.test/neuve.jpg", AUTRE_QUARTIER),
                u -> u.toBuilder().nom("Autre nom").telephone("0102030405").photoUrl("https://cdn.example.test/neuve.jpg")
                    .quartierId(AUTRE_QUARTIER).build(),
                "nom", "telephone", "photoUrl", "quartierId"),
            modification("modifierProfil, nom seul",
                u -> u.modifierProfil("Autre nom", null, null, null), u -> u.toBuilder().nom("Autre nom").build(), "nom"),
            modification("modifierProfil, téléphone seul",
                u -> u.modifierProfil(null, "0102030405", null, null), u -> u.toBuilder().telephone("0102030405").build(),
                "telephone"),
            modification("modifierProfil, photo seule",
                u -> u.modifierProfil(null, null, "https://cdn.example.test/neuve.jpg", null),
                u -> u.toBuilder().photoUrl("https://cdn.example.test/neuve.jpg").build(), "photoUrl"),
            modification("modifierProfil, quartier seul",
                u -> u.modifierProfil(null, null, null, AUTRE_QUARTIER), u -> u.toBuilder().quartierId(AUTRE_QUARTIER).build(),
                "quartierId"),
            modification("modifierProfil, aucun champ", u -> u.modifierProfil(null, null, null, null), u -> u),
            modification("basculerActivation",
                User::basculerActivation,
                u -> u.toBuilder().actif(!u.isActif()).versionJetons(u.getVersionJetons() + 1).build(), "actif",
                "versionJetons"),
            modification("basculerVerification",
                User::basculerVerification, u -> u.toBuilder().verifie(!u.isVerifie()).build(), "verifie"),
            modification("reactiver",
                u -> u.reactiver("$2a$10$nouvelle-empreinte"),
                u -> u.toBuilder().password("$2a$10$nouvelle-empreinte").actif(true).versionJetons(u.getVersionJetons() + 1)
                    .build(), "password", "actif", "versionJetons"));
        return modifications.stream().flatMap(m -> Stream.of(
            avecEtat(m, true, true), avecEtat(m, true, false), avecEtat(m, false, true), avecEtat(m, false, false)));
    }

    @Test
    @DisplayName("deux bascules de la vérification rendent l'utilisateur d'origine ; de l'activation aussi, sauf la version des "
        + "jetons, avancée de deux : une réactivation ne fait pas revivre les jetons d'avant (#29)")
    void deuxBasculesRendentLOriginal() {
        User original = utilisateurDontChaqueChampEstRenseigne();

        User reactive = original.basculerActivation().basculerActivation();
        assertThat(reactive).usingRecursiveComparison().ignoringFields("versionJetons").isEqualTo(original);
        assertThat(reactive.getVersionJetons()).isEqualTo(original.getVersionJetons() + 2);
        assertThat(original.basculerVerification().basculerVerification()).usingRecursiveComparison().isEqualTo(original);
    }

    @Test
    @DisplayName("état du compte (#29) : activation, rôle et version des jetons de l'utilisateur")
    void etatCompte() {
        User yao = utilisateurDontChaqueChampEstRenseigne();

        assertThat(yao.etatCompte()).isEqualTo(new EtatCompte(true, UserRole.PRESTATAIRE, 3));
        assertThat(yao.basculerActivation().etatCompte()).isEqualTo(new EtatCompte(false, UserRole.PRESTATAIRE, 4));
    }

    @Test
    @DisplayName("un jeton émis avant une désactivation est refusé après la réactivation (#29)")
    void reactivationNeFaitPasRevivreLesJetons() {
        User yao = utilisateurDontChaqueChampEstRenseigne();
        int versionDuJeton = yao.getVersionJetons();

        User reactive = yao.basculerActivation().basculerActivation();

        assertThatThrownBy(() -> reactive.etatCompte().admettre(UserRole.PRESTATAIRE, versionDuJeton))
            .isInstanceOf(SessionRevoqueeException.class);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = UserRole.class, names = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("inscrire : compte actif et NON vérifié, sans photo ni quartier ; identifiant et dates laissés à l'enregistrement")
    void inscrire(UserRole role) {
        User inscrit = User.inscrire("Awa Cliente", "awa@example.test", "0700000002", "$2a$10$empreinte", role);

        assertThat(inscrit).usingRecursiveComparison().isEqualTo(User.builder()
            .nom("Awa Cliente")
            .email("awa@example.test")
            .telephone("0700000002")
            .password("$2a$10$empreinte")
            .role(role)
            .actif(true)
            .build());
        assertThat(inscrit.isVerifie()).isFalse();
        assertThat(inscrit.getVersionJetons()).as("version des jetons d'un compte neuf").isZero();
    }

    @Test
    @DisplayName("nouvel administrateur : nommé « Administrateur », actif, NON vérifié ; identifiant et dates laissés à l'enregistrement")
    void nouvelAdministrateur() {
        User admin = User.nouvelAdministrateur("admin@example.test", "$2a$10$empreinte");

        assertThat(admin).usingRecursiveComparison().isEqualTo(User.builder()
            .nom("Administrateur")
            .email("admin@example.test")
            .password("$2a$10$empreinte")
            .role(UserRole.ADMIN)
            .actif(true)
            .build());
        assertThat(admin.isVerifie()).isFalse();
        assertThat(admin.getVersionJetons()).as("version des jetons d'un compte neuf").isZero();
    }

    private static Arguments modification(String nom, UnaryOperator<User> appliquer, UnaryOperator<User> oracle,
                                          String... champsVises) {
        return Arguments.of(nom, appliquer, oracle, champsVises);
    }

    private static Arguments avecEtat(Arguments modification, boolean actif, boolean verifie) {
        Object[] m = modification.get();
        return Arguments.of(m[0], m[1], m[2], actif, verifie, m[3]);
    }

    /** Une nouvelle instance à chaque appel : la comparaison ne peut pas porter sur un objet partagé. */
    private static User compte(boolean actif, boolean verifie) {
        return utilisateurDontChaqueChampEstRenseigne().toBuilder().actif(actif).verifie(verifie).build();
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
            .versionJetons(3)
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

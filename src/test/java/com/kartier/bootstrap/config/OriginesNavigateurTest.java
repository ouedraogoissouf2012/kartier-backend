package com.kartier.bootstrap.config;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Origines navigateur (#34) : une seule liste, pour le CORS de l'API et la poignée de main du WebSocket, validée au
 * démarrage. Ces tests passent par le validateur Jakarta, comme Spring Boot au moment de la liaison ({@code @Validated}) ;
 * {@code ProfilsTest} vérifie la liaison elle-même et le refus de démarrer.
 */
class OriginesNavigateurTest {

    private static final ValidatorFactory FABRIQUE = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATEUR = FABRIQUE.getValidator();

    @AfterAll
    static void fermer() {
        FABRIQUE.close();
    }

    private static OriginesNavigateur origines(boolean exigerHttps, String... origines) {
        return new OriginesNavigateur(Arrays.asList(origines), exigerHttps);
    }

    /**
     * Les messages des violations, triés. Chacune est rattachée à la propriété des origines : c'est ce qui permet à Spring
     * Boot d'afficher, au refus de démarrer, la propriété, la liste lue et la ligne de configuration qui la lit.
     */
    private static List<String> refus(OriginesNavigateur origines) {
        Set<ConstraintViolation<OriginesNavigateur>> violations = VALIDATEUR.validate(origines);
        assertThat(violations).allSatisfy(violation ->
            assertThat(violation.getPropertyPath()).hasToString("originesAutorisees"));
        return violations.stream().map(ConstraintViolation::getMessage).sorted().toList();
    }

    @Test
    @DisplayName("espaces autour d'une origine et entrées vides (virgule en trop) ignorés ; liste figée")
    void normalisation() {
        OriginesNavigateur lues = origines(true, " https://admin.exemple.ci ", "", "  ", "https://app.exemple.ci");

        assertThat(lues.originesAutorisees()).containsExactly("https://admin.exemple.ci", "https://app.exemple.ci");
        assertThatThrownBy(() -> lues.originesAutorisees().add("https://autre.exemple.ci"))
            .isInstanceOf(UnsupportedOperationException.class);
        assertThat(new OriginesNavigateur(null, true).originesAutorisees()).isEmpty();
    }

    @Test
    @DisplayName("la liste lue est une copie : modifier la liste d'origine ne change rien")
    void copieDefensive() {
        List<String> source = new ArrayList<>(List.of("https://admin.exemple.ci"));
        OriginesNavigateur lues = new OriginesNavigateur(source, true);

        source.add("https://intrus.exemple.ci");

        assertThat(lues.originesAutorisees()).containsExactly("https://admin.exemple.ci");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://admin.exemple.ci", "https://admin.exemple.ci:8443", "https://exemple.ci",
        "https://sous.domaine.exemple.ci", "https://192.0.2.10", "https://[2001:db8::1]:8443"})
    @DisplayName("origines https bien formées : acceptées quand https est exigé")
    void httpsAcceptees(String origine) {
        assertThat(refus(origines(true, origine))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:4200", "http://localhost:3000", "http://127.0.0.1:4200", "http://[::1]:4200",
        "https://admin.exemple.ci"})
    @DisplayName("http accepté quand https n'est pas exigé (profil dev)")
    void httpAccepteSansExigence(String origine) {
        assertThat(refus(origines(false, origine))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://admin.exemple.ci", "http://localhost:4200"})
    @DisplayName("http refusé quand https est exigé (profil prod), avec la règle dans le message")
    void httpRefuseSiHttpsExige(String origine) {
        assertThat(refus(origines(true, "https://admin.exemple.ci", origine)))
            .containsExactly("« " + origine + " » : https obligatoire dans ce profil (kartier.cors.exiger-https)");
    }

    @Test
    @DisplayName("aucune origine (liste vide, entrées vides, absente) : refus qui nomme la variable à définir")
    void aucuneOrigine() {
        String attendu = "aucune origine navigateur : définir KARTIER_CORS_ORIGINES, origines du client web séparées par "
            + "des virgules (exemple : https://admin.exemple.ci)";

        assertThat(refus(origines(true))).containsExactly(attendu);
        assertThat(refus(origines(false, "", " "))).containsExactly(attendu);
        assertThat(refus(new OriginesNavigateur(null, false))).containsExactly(attendu);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "https://*.exemple.ci", "http://localhost:*"})
    @DisplayName("joker refusé, même accompagné d'origines valides (#22)")
    void jokerRefuse(String joker) {
        assertThat(refus(origines(false, "https://admin.exemple.ci", joker)))
            .containsExactly("« " + joker + " » : joker refusé, lister chaque origine");
    }

    @ParameterizedTest(name = "« {0} » → « {1} »")
    @CsvSource({
        "https://admin.exemple.ci/,      https://admin.exemple.ci",
        "https://admin.exemple.ci/admin, https://admin.exemple.ci",
        "https://admin.exemple.ci?x=1,   https://admin.exemple.ci",
        "https://admin.exemple.ci#ancre, https://admin.exemple.ci",
        "https://moi@admin.exemple.ci,   https://admin.exemple.ci",
        "https://Admin.Exemple.CI,       https://admin.exemple.ci",
        "HTTPS://admin.exemple.ci,       https://admin.exemple.ci",
        "https://admin.exemple.ci:443,   https://admin.exemple.ci",
        "http://localhost:80,            http://localhost",
        "https://admin.exemple.ci:,      https://admin.exemple.ci"
    })
    @DisplayName("origine qui ne s'écrit pas comme le navigateur l'envoie : refus, avec la forme à écrire")
    void formeNonCanonique(String ecrite, String attendue) {
        assertThat(refus(origines(false, ecrite))).containsExactly("« " + ecrite + " » : écrire « " + attendue
            + " », comme le navigateur l'envoie (minuscules, sans chemin, sans barre oblique finale ni port par défaut)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin.exemple.ci", "null", "file:///srv/kartier", "ftp://exemple.ci", "ws://exemple.ci",
        "wss://exemple.ci", "chrome-extension://abcdef", "https://", "https://exemple.ci:0", "https://exemple.ci:65536",
        "https://exe mple.ci", "//exemple.ci", "https://exemple.ci:-1"})
    @DisplayName("valeur qui n'est pas une origine http(s) (dont « null », envoyé par les documents isolés) : refus")
    void pasUneOrigine(String valeur) {
        assertThat(refus(origines(false, valeur))).containsExactly("« " + valeur
            + " » n'est pas une origine http(s) : attendu schéma://hôte[:port] (exemple : https://admin.exemple.ci)");
    }

    @Test
    @DisplayName("ports extrêmes valides acceptés (1 et 65535)")
    void portsExtremes() {
        assertThat(refus(origines(true, "https://exemple.ci:1", "https://exemple.ci:65535"))).isEmpty();
    }

    @Test
    @DisplayName("une violation par origine fautive, rattachée à la propriété : l'exploitant les voit toutes d'un coup")
    void unRefusParOrigineFautive() {
        assertThat(refus(origines(true, "https://admin.exemple.ci/", "http://app.exemple.ci", "https://ok.exemple.ci", "*")))
            .hasSize(3);
    }

    /**
     * Le message d'une violation est un modèle : sans échappement, {@code {message}} (attribut de la contrainte) y serait
     * remplacé par « origines navigateur invalides ». Les deux autres formes restent littérales, échappées ou non : elles
     * vérifient que l'échappement ne les abîme pas.
     */
    @Test
    @DisplayName("une valeur qui contient un paramètre de message, un ${…} ou une barre oblique inverse est citée telle quelle")
    void valeurCiteeTelleQuelle() {
        assertThat(refus(origines(false, "https://{message}.ci", "https://${java.version}.ci", "https://a\\b.ci")))
            .containsExactly(
                "« https://${java.version}.ci » n'est pas une origine http(s) : attendu schéma://hôte[:port] "
                    + "(exemple : https://admin.exemple.ci)",
                "« https://a\\b.ci » n'est pas une origine http(s) : attendu schéma://hôte[:port] "
                    + "(exemple : https://admin.exemple.ci)",
                "« https://{message}.ci » n'est pas une origine http(s) : attendu schéma://hôte[:port] "
                    + "(exemple : https://admin.exemple.ci)");
    }

    @Test
    @DisplayName("configuration valide : aucune violation, et la liste est servie telle quelle, dans l'ordre")
    void valide() {
        OriginesNavigateur lues = origines(true, "https://admin.exemple.ci", "https://app.exemple.ci:8443");

        assertThat(VALIDATEUR.validate(lues)).isEmpty();
        assertThat(lues.originesAutorisees()).containsExactly("https://admin.exemple.ci", "https://app.exemple.ci:8443");
    }
}

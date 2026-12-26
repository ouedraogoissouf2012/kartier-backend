package com.kartier.bootstrap.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Refus de démarrer sans profil choisi, ou avec dev et prod ensemble (#34). */
class VerificationProfilTest {

    private static final String SANS_PROFIL = "Aucun profil choisi (profils actifs : %s) : définir "
        + "SPRING_PROFILES_ACTIVE=prod en production, ou SPRING_PROFILES_ACTIVE=dev sur un poste de développement "
        + "(docs/configuration.md)";

    private final VerificationProfil verification = new VerificationProfil();

    private void verifier(MockEnvironment environnement) {
        verification.postProcessEnvironment(environnement, new SpringApplication());
    }

    private static MockEnvironment actifs(String... profils) {
        MockEnvironment environnement = new MockEnvironment();
        environnement.setActiveProfiles(profils);
        return environnement;
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "prod", "prod,surveillance", "local,dev"})
    @DisplayName("exactement un des profils dev ou prod, avec d'autres éventuellement : démarrage accepté")
    void accepte(String profils) {
        assertThatCode(() -> verifier(actifs(profils.split(",")))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("aucun profil actif : refus, qui dit quoi définir")
    void aucunProfil() {
        assertThatThrownBy(() -> verifier(actifs()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(SANS_PROFIL.formatted("aucun"));
    }

    @Test
    @DisplayName("ni dev ni prod parmi les profils actifs : refus, qui les cite")
    void niDevNiProd() {
        assertThatThrownBy(() -> verifier(actifs("surveillance", "local")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(SANS_PROFIL.formatted("surveillance, local"));
    }

    @Test
    @DisplayName("dev et prod ensemble : refus, les réglages de l'un défont ceux de l'autre")
    void devEtProd() {
        assertThatThrownBy(() -> verifier(actifs("prod", "dev")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Les profils dev et prod sont actifs ensemble (profils actifs : prod, dev) : n'en choisir qu'un "
                + "dans SPRING_PROFILES_ACTIVE (docs/configuration.md)");
    }

    @Test
    @DisplayName("profil par défaut choisi explicitement (spring.profiles.default=dev), aucun actif : accepté, comme Spring")
    void profilParDefautExplicite() {
        MockEnvironment environnement = new MockEnvironment();
        environnement.setDefaultProfiles("dev");

        assertThatCode(() -> verifier(environnement)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("contrôle placé juste après la lecture de la configuration (profils des fichiers compris)")
    void ordre() {
        assertThat(verification.getOrder()).isEqualTo(ConfigDataEnvironmentPostProcessor.ORDER + 1);
    }

    // --- Démarrage réel : enregistrement dans META-INF/spring.factories --------------------------------------------------

    @Configuration(proxyBeanMethods = false)
    static class Vide {
    }

    /** Application minimale, sans les variables d'environnement du poste (SPRING_PROFILES_ACTIVE…). */
    private static SpringApplication application() {
        StandardEnvironment environnement = new StandardEnvironment();
        environnement.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        SpringApplication application = new SpringApplication(Vide.class);
        application.setEnvironment(environnement);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setBannerMode(Banner.Mode.OFF);
        application.setLogStartupInfo(false);
        application.setRegisterShutdownHook(false);
        return application;
    }

    @Test
    @DisplayName("démarrage réel avec le seul application.yml de l'application : refusé, faute de profil")
    void demarrageSansProfilRefuse() {
        assertThatThrownBy(() -> application().run("--spring.config.location=classpath:/application.yml"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(SANS_PROFIL.formatted("aucun"));
    }

    @Test
    @DisplayName("démarrage réel, profil dev activé par un fichier de configuration (celui des tests) : accepté")
    void demarrageAvecProfilDUnFichier() {
        try (ConfigurableApplicationContext contexte = application().run()) {
            assertThat(contexte.getEnvironment().getActiveProfiles()).containsExactly("dev");
        }
    }
}

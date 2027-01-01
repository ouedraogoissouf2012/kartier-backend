package com.kartier.bootstrap.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.ErrorProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Profils {@code dev} et {@code prod} (#34), lus dans les vrais fichiers {@code application*.yml} de l'application :
 * origines navigateur (liaison, validation, repli sur l'ancienne variable), journaux, documentation de l'API, détails
 * d'erreur, secrets.
 *
 * <p>{@link ConfigDataApplicationContextInitializer} charge la configuration comme Spring Boot au démarrage (fichiers,
 * profils, marqueurs {@code ${…}}), sans toucher à la journalisation de la JVM des tests. Les valeurs de
 * {@code withPropertyValues} tiennent le rôle des variables d'environnement : comme elles, elles priment sur les fichiers.
 * Le profil {@code dev} posé par {@code src/test/resources/application.properties} est remplacé par celui de chaque test.
 */
class ProfilsTest {

    private static final String AUCUNE_ORIGINE = "aucune origine navigateur : définir KARTIER_CORS_ORIGINES";

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
        .withInitializer(ProfilsTest::sansVariablesDuPoste)
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(LiaisonDesOrigines.class);

    /** Les variables d'environnement du poste ({@code SPRING_PROFILES_ACTIVE}, {@code KARTIER_*}…) ne changent rien ici. */
    private static void sansVariablesDuPoste(ConfigurableApplicationContext ctx) {
        ctx.getEnvironment().getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    }

    /** Enregistre les origines comme l'application ({@code SecurityConfig}) : liaison et validation de Spring Boot. */
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OriginesNavigateur.class)
    static class LiaisonDesOrigines {
    }

    private static OriginesNavigateur origines(AssertableApplicationContext ctx) {
        assertThat(ctx).hasNotFailed();
        return ctx.getBean(OriginesNavigateur.class);
    }

    private static void refuse(AssertableApplicationContext ctx, String raison) {
        assertThat(ctx).hasFailed();
        assertThat(ctx).getFailure()
            .hasRootCauseInstanceOf(BindValidationException.class)
            .rootCause().hasMessageContaining(raison);
    }

    private static <T> T lier(Environment environnement, String prefixe, Class<T> type) {
        return Binder.get(environnement).bindOrCreate(prefixe, type);
    }

    @Nested
    @DisplayName("profil dev")
    class Dev {

        private final ApplicationContextRunner dev = contexte.withPropertyValues("spring.profiles.active=dev");

        @Test
        @DisplayName("origines du client web local par défaut, http accepté")
        void originesLocales() {
            dev.run(ctx -> {
                assertThat(origines(ctx).originesAutorisees()).containsExactly("http://localhost:4200", "http://localhost:3000");
                assertThat(origines(ctx).exigerHttps()).isFalse();
            });
        }

        @Test
        @DisplayName("KARTIER_CORS_ORIGINES remplace les origines locales")
        void originesDeLEnvironnement() {
            dev.withPropertyValues("KARTIER_CORS_ORIGINES=http://localhost:5173, https://recette.exemple.ci")
                .run(ctx -> assertThat(origines(ctx).originesAutorisees())
                    .containsExactly("http://localhost:5173", "https://recette.exemple.ci"));
        }

        @Test
        @DisplayName("une origine mal écrite refuse le démarrage, en dev aussi")
        void origineMalEcrite() {
            dev.withPropertyValues("KARTIER_CORS_ORIGINES=http://localhost:4200/")
                .run(ctx -> refuse(ctx, "« http://localhost:4200/ » : écrire « http://localhost:4200 »"));
        }

        @Test
        @DisplayName("base PostgreSQL locale par défaut ; DB_URL et DB_USERNAME la remplacent")
        void baseLocale() {
            dev.run(ctx -> {
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://localhost:5432/kartier_db");
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.username")).isEqualTo("postgres");
            });
            dev.withPropertyValues("DB_URL=jdbc:postgresql://db.exemple:5433/kartier", "DB_USERNAME=kartier").run(ctx -> {
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://db.exemple:5433/kartier");
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.username")).isEqualTo("kartier");
            });
        }

        @Test
        @DisplayName("journaux de l'application en DEBUG ; documentation de l'API publiée")
        void journauxEtDocumentation() {
            dev.run(ctx -> {
                Environment environnement = ctx.getEnvironment();
                assertThat(environnement.getProperty("logging.level.com.kartier", LogLevel.class)).isEqualTo(LogLevel.DEBUG);
                assertThat(environnement.getProperty("springdoc.api-docs.enabled", Boolean.class, true)).isTrue();
                assertThat(environnement.getProperty("springdoc.swagger-ui.enabled", Boolean.class, true)).isTrue();
            });
        }
    }

    @Nested
    @DisplayName("profil prod")
    class Prod {

        private final ApplicationContextRunner prod = contexte.withPropertyValues("spring.profiles.active=prod");

        @Test
        @DisplayName("origines lues dans KARTIER_CORS_ORIGINES, https exigé")
        void originesDeLEnvironnement() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci,https://app.exemple.ci").run(ctx -> {
                assertThat(origines(ctx).originesAutorisees()).containsExactly("https://admin.exemple.ci", "https://app.exemple.ci");
                assertThat(origines(ctx).exigerHttps()).isTrue();
            });
        }

        @Test
        @DisplayName("sans KARTIER_CORS_ORIGINES : refus de démarrer, aucune origine locale reprise du profil dev")
        void sansOrigine() {
            prod.run(ctx -> refuse(ctx, AUCUNE_ORIGINE));
        }

        @Test
        @DisplayName("KARTIER_CORS_ORIGINES vide : refus de démarrer")
        void originesVides() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=").run(ctx -> refuse(ctx, AUCUNE_ORIGINE));
        }

        @Test
        @DisplayName("origine http : refus de démarrer")
        void origineHttp() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci,http://admin.exemple.ci")
                .run(ctx -> refuse(ctx, "« http://admin.exemple.ci » : https obligatoire dans ce profil"));
        }

        @Test
        @DisplayName("joker : refus de démarrer")
        void joker() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=*").run(ctx -> refuse(ctx, "« * » : joker refusé"));
        }

        @Test
        @DisplayName("repli : KARTIER_WS_ORIGINES (#22) seule est reprise pour le CORS et le WebSocket")
        void repliSurLAncienneVariable() {
            prod.withPropertyValues("KARTIER_WS_ORIGINES=https://admin.exemple.ci")
                .run(ctx -> assertThat(origines(ctx).originesAutorisees()).containsExactly("https://admin.exemple.ci"));
        }

        @Test
        @DisplayName("KARTIER_CORS_ORIGINES l'emporte sur KARTIER_WS_ORIGINES")
        void nouvelleVariablePrioritaire() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci", "KARTIER_WS_ORIGINES=https://ancien.exemple.ci")
                .run(ctx -> assertThat(origines(ctx).originesAutorisees()).containsExactly("https://admin.exemple.ci"));
        }

        @Test
        @DisplayName("journaux de l'application en INFO, ni SQL ni valeurs liées")
        void journaux() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                Environment environnement = ctx.getEnvironment();
                assertThat(environnement.getProperty("logging.level.com.kartier", LogLevel.class)).isEqualTo(LogLevel.INFO);
                assertThat(environnement.getProperty("spring.jpa.show-sql", Boolean.class)).isFalse();
                assertThat(environnement.getProperty("logging.level.org.hibernate.SQL", LogLevel.class)).isEqualTo(LogLevel.WARN);
                assertThat(environnement.getProperty("logging.level.org.hibernate.orm.jdbc.bind", LogLevel.class))
                    .isEqualTo(LogLevel.WARN);
            });
        }

        @Test
        @DisplayName("documentation de l'API (OpenAPI, Swagger UI) désactivée")
        void documentationDesactivee() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                Environment environnement = ctx.getEnvironment();
                assertThat(environnement.getProperty("springdoc.api-docs.enabled", Boolean.class, true)).isFalse();
                assertThat(environnement.getProperty("springdoc.swagger-ui.enabled", Boolean.class, true)).isFalse();
            });
        }

        @Test
        @DisplayName("page d'erreur de repli : ni message, ni exception, ni trace, ni erreurs de validation")
        void aucunDetailDErreur() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                ErrorProperties erreurs = lier(ctx.getEnvironment(), "server.error", ErrorProperties.class);
                assertThat(erreurs.getIncludeMessage()).isEqualTo(ErrorProperties.IncludeAttribute.NEVER);
                assertThat(erreurs.getIncludeBindingErrors()).isEqualTo(ErrorProperties.IncludeAttribute.NEVER);
                assertThat(erreurs.getIncludeStacktrace()).isEqualTo(ErrorProperties.IncludeAttribute.NEVER);
                assertThat(erreurs.isIncludeException()).isFalse();
            });
        }

        @Test
        @DisplayName("aucune base locale supposée : DB_URL et DB_USERNAME viennent de l'environnement")
        void baseDeLEnvironnement() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.url")).isEmpty();
                assertThat(ctx.getEnvironment().getProperty("spring.datasource.username")).isEmpty();
            });
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci",
                "DB_URL=jdbc:postgresql://db.exemple:5432/kartier", "DB_USERNAME=kartier").run(ctx -> {
                    assertThat(ctx.getEnvironment().getProperty("spring.datasource.url"))
                        .isEqualTo("jdbc:postgresql://db.exemple:5432/kartier");
                    assertThat(ctx.getEnvironment().getProperty("spring.datasource.username")).isEqualTo("kartier");
                });
        }

        @Test
        @DisplayName("aucun secret dans les fichiers : sans environnement, chaque secret est vide (l'application refuse alors de démarrer)")
        void aucunSecretParDefaut() {
            prod.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                Environment environnement = ctx.getEnvironment();
                assertThat(environnement.getProperty("kartier.jwt.secret")).isEmpty();
                assertThat(environnement.getProperty("spring.datasource.password")).isEmpty();
                assertThat(environnement.getProperty("kartier.kyc.cle-chiffrement")).isEmpty();
                assertThat(environnement.getProperty("kartier.admin.mot-de-passe")).isEmpty();
            });
        }
    }

    @Nested
    @DisplayName("sans profil")
    class SansProfil {

        /** Seul le fichier commun de l'application, sans le complément des tests (qui active dev). */
        private final ApplicationContextRunner commun =
            contexte.withPropertyValues("spring.config.location=classpath:/application.yml");

        @Test
        @DisplayName("application.yml n'active aucun profil (le choix revient à SPRING_PROFILES_ACTIVE)")
        void aucunProfilForce() {
            commun.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci")
                .run(ctx -> assertThat(ctx.getEnvironment().getActiveProfiles()).isEmpty());
        }

        @Test
        @DisplayName("rien de propre au développement : ni journaux DEBUG, ni base locale, https exigé")
        void rienDuDeveloppement() {
            commun.withPropertyValues("KARTIER_CORS_ORIGINES=https://admin.exemple.ci").run(ctx -> {
                Environment environnement = ctx.getEnvironment();
                assertThat(environnement.getProperty("logging.level.com.kartier")).isNull();
                assertThat(environnement.getProperty("spring.datasource.url")).isEmpty();
                assertThat(environnement.getProperty("spring.datasource.username")).isEmpty();
                assertThat(origines(ctx).exigerHttps()).isTrue();
            });
        }

        @Test
        @DisplayName("aucune origine par défaut : refus de démarrer")
        void aucuneOrigineParDefaut() {
            commun.run(ctx -> refuse(ctx, AUCUNE_ORIGINE));
        }
    }
}

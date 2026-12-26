package com.kartier.bootstrap.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/**
 * Refuse le démarrage tant que le profil n'est pas choisi (#34) : exactement un des profils {@code dev} et {@code prod} doit
 * être actif ({@code SPRING_PROFILES_ACTIVE}), d'autres pouvant s'y ajouter.
 *
 * <p>Sans profil, l'application ne doit ni deviner ni démarrer avec les réglages du développement là où elle serait en
 * production (journaux DEBUG, documentation de l'API publiée, origines locales) : elle s'arrête en disant quoi définir.
 * Les deux à la fois se contredisent (l'ordre d'activation déciderait en silence) : refus aussi. Un profil choisi par
 * défaut explicitement ({@code spring.profiles.default}) compte, comme pour Spring. Décision : ADR 0015.
 *
 * <p>Enregistré dans {@code META-INF/spring.factories} et exécuté juste après la lecture de la configuration (profils
 * activés par un fichier compris), avant la création du moindre bean : sinon, une autre erreur causée par l'absence de
 * profil (aucune origine navigateur, par exemple) masquerait la vraie.
 */
public class VerificationProfil implements EnvironmentPostProcessor, Ordered {

    static final String DEV = "dev";
    static final String PROD = "prod";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environnement, SpringApplication application) {
        boolean dev = environnement.acceptsProfiles(Profiles.of(DEV));
        boolean prod = environnement.acceptsProfiles(Profiles.of(PROD));
        if (dev && prod) {
            throw new IllegalStateException("Les profils dev et prod sont actifs ensemble (profils actifs : "
                + actifs(environnement) + ") : n'en choisir qu'un dans SPRING_PROFILES_ACTIVE (docs/configuration.md)");
        }
        if (!dev && !prod) {
            throw new IllegalStateException("Aucun profil choisi (profils actifs : " + actifs(environnement) + ") : définir "
                + "SPRING_PROFILES_ACTIVE=prod en production, ou SPRING_PROFILES_ACTIVE=dev sur un poste de développement "
                + "(docs/configuration.md)");
        }
    }

    private static String actifs(ConfigurableEnvironment environnement) {
        String[] actifs = environnement.getActiveProfiles();
        return actifs.length == 0 ? "aucun" : String.join(", ", actifs);
    }

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }
}

package com.kartier.bootstrap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Horloge de l'application, injectée dans les use cases qui datent ou comparent des dates (#49 : proposition,
 * expiration et clôture des devis). Les tests la remplacent par {@link Clock#fixed} : aucune règle ne dépend de
 * l'heure réelle d'exécution. Fuseau par défaut de la JVM, comme les dates déjà produites par Hibernate.
 */
@Configuration
public class HorlogeConfig {

    @Bean
    public Clock horloge() {
        return Clock.systemDefaultZone();
    }
}

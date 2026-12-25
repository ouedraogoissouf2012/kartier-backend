package com.kartier.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base PostgreSQL réelle pour les tests d'intégration ({@code *IT}, joués par failsafe en {@code mvn verify}).
 *
 * <p>Un seul conteneur par JVM (motif « singleton container » de Testcontainers), partagé par toutes les classes
 * qui héritent de celle-ci ; il est supprimé à la fin de la JVM. Les migrations Flyway y sont jouées au démarrage
 * du contexte Spring, puis Hibernate valide le mapping des entités ({@code ddl-auto: validate}). Même version
 * majeure que la base de production (PostgreSQL 15).
 *
 * <p>Les tests n'effacent rien : chacun crée ses propres utilisateurs et demandes, avec des identifiants neufs.
 */
public abstract class AvecPostgresReel {

    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:15"));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void baseDeDonnees(DynamicPropertyRegistry proprietes) {
        proprietes.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        proprietes.add("spring.datasource.username", POSTGRES::getUsername);
        proprietes.add("spring.datasource.password", POSTGRES::getPassword);
    }
}

package com.kartier.bootstrap.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.stereotype.Component;

/**
 * Refuse le démarrage sans mot de passe de base de données (#23), avant toute tentative de connexion.
 *
 * <p>Pourquoi ce contrôle : un marqueur {@code ${DB_PASSWORD}} sans valeur n'arrête pas Spring Boot, dont le
 * lieur de propriétés ignore les marqueurs non résolus. La chaîne littérale était alors envoyée à PostgreSQL,
 * et l'échec n'apparaissait que plus tard (« password authentication failed »), sans nommer la variable.
 */
@Component
public class VerificationMotDePasseBase implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String nom) {
        if (bean instanceof DataSourceProperties proprietes) {
            String motDePasse = proprietes.getPassword();
            if (motDePasse == null || motDePasse.isBlank() || motDePasse.contains("${")) {
                throw new IllegalStateException(
                    "DB_PASSWORD manquant : fournir le mot de passe PostgreSQL en variable d'environnement "
                        + "(DB_PASSWORD ou SPRING_DATASOURCE_PASSWORD)");
            }
        }
        return bean;
    }
}

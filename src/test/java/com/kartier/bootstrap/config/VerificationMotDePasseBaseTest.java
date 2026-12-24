package com.kartier.bootstrap.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Sans mot de passe de base, l'application refuse de démarrer avec un message clair (#23). Sans ce contrôle,
 * Spring Boot transmettait la chaîne littérale « ${DB_PASSWORD} » à PostgreSQL (échec tardif et trompeur).
 */
class VerificationMotDePasseBaseTest {

    private final VerificationMotDePasseBase verification = new VerificationMotDePasseBase();

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "${DB_PASSWORD}"})
    @DisplayName("mot de passe absent, vide ou marqueur non résolu : refus avec la variable à définir")
    void motDePasseManquant(String motDePasse) {
        DataSourceProperties proprietes = new DataSourceProperties();
        proprietes.setPassword(motDePasse);

        assertThatThrownBy(() -> verification.postProcessAfterInitialization(proprietes, "dataSourceProperties"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    @DisplayName("mot de passe fourni : les propriétés passent inchangées")
    void motDePasseFourni() {
        DataSourceProperties proprietes = new DataSourceProperties();
        proprietes.setPassword("un-mot-de-passe");

        assertThat(verification.postProcessAfterInitialization(proprietes, "dataSourceProperties")).isSameAs(proprietes);
    }

    @Test
    @DisplayName("les autres beans ne sont pas concernés")
    void autresBeans() {
        Object bean = new Object();

        assertThat(verification.postProcessAfterInitialization(bean, "autre")).isSameAs(bean);
    }
}

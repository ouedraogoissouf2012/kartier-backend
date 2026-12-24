package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ce service perd aujourd'hui « vérifié » et la date de mise à jour (#26) : ces deux champs sont
 * exclus des comparaisons ci-dessous pour ne pas figer le défaut. La révocation des jetons d'un
 * compte désactivé relève de #29.
 */
class ToggleUserActifServiceTest {

    private static final UUID ID = UUID.randomUUID();

    private InMemoryUserStore users;
    private ToggleUserActifService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new ToggleUserActifService(users, users);
    }

    @Test
    @DisplayName("un compte actif est désactivé, et inversement")
    void basculeLActivation() {
        users.existe(Utilisateurs.prestataire(ID));

        assertThat(service.execute(ID).isActif()).isFalse();
        assertThat(service.execute(ID).isActif()).isTrue();
        assertThat(users.misesAJour()).hasSize(2);
    }

    @Test
    @DisplayName("l'identité du compte est conservée (nom, email, mot de passe, rôle, quartier, création)")
    void conserveLIdentite() {
        users.existe(Utilisateurs.prestataire(ID));

        User resultat = service.execute(ID);

        assertThat(resultat)
            .usingRecursiveComparison()
            .ignoringFields("actif", "verifie", "updatedAt")
            .isEqualTo(Utilisateurs.prestataire(ID));
    }

    @Test
    @DisplayName("un administrateur ne peut pas être désactivé, rien n'est enregistré")
    void administrateurProtege() {
        users.existe(Utilisateurs.admin(ID));

        assertThatThrownBy(() -> service.execute(ID)).isInstanceOf(IllegalStateException.class);
        assertThat(users.misesAJour()).isEmpty();
    }

    @Test
    @DisplayName("utilisateur introuvable : erreur explicite, rien n'est enregistré")
    void introuvable() {
        assertThatThrownBy(() -> service.execute(ID))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining(ID.toString());
        assertThat(users.misesAJour()).isEmpty();
    }
}

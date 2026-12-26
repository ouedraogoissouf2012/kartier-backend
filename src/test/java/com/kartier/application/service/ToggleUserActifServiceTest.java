package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Activation et désactivation d'un compte par l'administrateur : seule l'activation change, tout le reste du compte
 * (vérification, identité, quartier, dates) est conservé ; le service perdait « vérifié » et la date de mise à jour
 * (#26). La révocation des jetons d'un compte désactivé relève de #29.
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

    @ParameterizedTest(name = "{0}, actif={1}, vérifié={2}")
    @CsvSource({
        "PRESTATAIRE, true, true", "PRESTATAIRE, true, false", "PRESTATAIRE, false, true", "PRESTATAIRE, false, false",
        "CLIENT, true, true", "CLIENT, false, false"})
    @DisplayName("seule l'activation change : vérification, identité, quartier et dates sont conservés (#26)")
    void seuleLActivationChange(UserRole role, boolean actif, boolean verifie) {
        users.existe(compte(role, actif, verifie));

        User resultat = service.execute(ID);

        assertThat(resultat.isActif()).isEqualTo(!actif);
        assertThat(users.findById(ID)).get()
            .usingRecursiveComparison()
            .ignoringFields("actif")
            .isEqualTo(compte(role, actif, verifie));
        assertThat(users.misesAJour()).singleElement().isSameAs(resultat);
    }

    @Test
    @DisplayName("deux bascules rendent le compte strictement identique à l'original")
    void deuxBasculesRendentLOriginal() {
        users.existe(compte(UserRole.PRESTATAIRE, true, true));

        service.execute(ID);
        service.execute(ID);

        assertThat(users.findById(ID)).get().usingRecursiveComparison().isEqualTo(compte(UserRole.PRESTATAIRE, true, true));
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

    /** Une nouvelle instance à chaque appel : la comparaison ne peut pas porter sur un objet partagé avec le service. */
    private static User compte(UserRole role, boolean actif, boolean verifie) {
        User base = role == UserRole.CLIENT ? Utilisateurs.client(ID) : Utilisateurs.prestataire(ID);
        return base.toBuilder().actif(actif).verifie(verifie).build();
    }
}

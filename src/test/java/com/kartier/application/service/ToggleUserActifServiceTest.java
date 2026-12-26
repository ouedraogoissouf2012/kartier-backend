package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.AccesUtilisateurRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest(name = "administrateur actif={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("un administrateur n'est ni désactivé ni réactivé : refus d'accès typé (403), rien n'est enregistré (#28)")
    void administrateurProtege(boolean actif) {
        users.existe(Utilisateurs.admin(ID).toBuilder().actif(actif).build());

        assertThatThrownBy(() -> service.execute(ID))
            .isExactlyInstanceOf(AccesUtilisateurRefuseException.class)
            .hasMessage("Le statut d'un administrateur ne peut pas être modifié")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        assertThat(users.misesAJour()).isEmpty();
        assertThat(users.findById(ID)).get().extracting(User::isActif).isEqualTo(actif);
    }

    @Test
    @DisplayName("utilisateur introuvable : 404 typé, sans l'identifiant dans le message, rien n'est enregistré (#28)")
    void introuvable() {
        users.existe(Utilisateurs.prestataire(UUID.randomUUID()));

        assertThatThrownBy(() -> service.execute(ID))
            .isExactlyInstanceOf(UtilisateurIntrouvableException.class)
            .hasMessage("Utilisateur introuvable")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.UTILISATEUR_INTROUVABLE);
        assertThat(users.misesAJour()).isEmpty();
    }

    /** Une nouvelle instance à chaque appel : la comparaison ne peut pas porter sur un objet partagé avec le service. */
    private static User compte(UserRole role, boolean actif, boolean verifie) {
        User base = role == UserRole.CLIENT ? Utilisateurs.client(ID) : Utilisateurs.prestataire(ID);
        return base.toBuilder().actif(actif).verifie(verifie).build();
    }
}

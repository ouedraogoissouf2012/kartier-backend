package com.kartier.application.service;

import com.kartier.application.fake.FakePasswordEncoder;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.LoginUserUseCase.Command;
import com.kartier.application.port.in.LoginUserUseCase.Result;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Décision de connexion. La révocation des jetons déjà émis relève de {@code VerifierSessionService} (#29) ; la limitation
 * des tentatives, de #35.
 */
class LoginUserServiceTest {

    private static final UUID ID = UUID.randomUUID();

    private InMemoryUserStore users;
    private List<User> jetonsEmisPour;
    private LoginUserService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        jetonsEmisPour = new ArrayList<>();
        service = new LoginUserService(users, user -> {
            jetonsEmisPour.add(user);
            return "jeton-" + user.getId();
        }, new FakePasswordEncoder());
    }

    @Test
    @DisplayName("identifiants valides : jeton du compte et identité renvoyés")
    void connexionReussie() {
        users.existe(Utilisateurs.prestataire(ID));

        Result resultat = service.execute(new Command("yao@example.test", "secret123"));

        assertThat(resultat.token()).isEqualTo("jeton-" + ID);
        assertThat(resultat.userId()).isEqualTo(ID.toString());
        assertThat(resultat.nom()).isEqualTo("Yao Prestataire");
        assertThat(resultat.email()).isEqualTo("yao@example.test");
        assertThat(resultat.role()).isEqualTo(UserRole.PRESTATAIRE);
    }

    @Test
    @DisplayName("le jeton est émis pour le compte tel qu'il est en base, avec sa version des jetons (#29)")
    void jetonDeLaVersionCourante() {
        User reactive = Utilisateurs.prestataire(ID).basculerActivation().basculerActivation();
        users.existe(reactive);

        service.execute(new Command("yao@example.test", "secret123"));

        assertThat(jetonsEmisPour).singleElement().extracting(User::getVersionJetons).isEqualTo(reactive.getVersionJetons());
    }

    @Test
    @DisplayName("email inconnu : identifiants refusés, aucun jeton émis")
    void emailInconnu() {
        users.existe(Utilisateurs.prestataire(ID));

        assertThatThrownBy(() -> service.execute(new Command("inconnu@example.test", "secret123")))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("mauvais mot de passe : identifiants refusés, aucun jeton émis")
    void mauvaisMotDePasse() {
        users.existe(Utilisateurs.prestataire(ID));

        assertThatThrownBy(() -> service.execute(new Command("yao@example.test", "mauvais")))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("compte désactivé, bon mot de passe : refus explicite COMPTE_DESACTIVE (403, #29), aucun jeton émis")
    void compteDesactive() {
        users.existe(Utilisateurs.prestataire(ID).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Command("yao@example.test", "secret123")))
            .isExactlyInstanceOf(CompteDesactiveException.class)
            .hasMessage("Compte désactivé")
            .extracting("code").isEqualTo(CodeRefus.COMPTE_DESACTIVE);
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("compte désactivé, mauvais mot de passe : identifiants refusés, rien n'est appris de l'état du compte")
    void compteDesactiveMauvaisMotDePasse() {
        users.existe(Utilisateurs.prestataire(ID).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Command("yao@example.test", "mauvais")))
            .isExactlyInstanceOf(InvalidCredentialsException.class);
        assertThat(jetonsEmisPour).isEmpty();
    }
}

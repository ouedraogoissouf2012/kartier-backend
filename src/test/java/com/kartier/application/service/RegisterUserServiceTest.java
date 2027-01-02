package com.kartier.application.service;

import com.kartier.application.fake.FakePasswordEncoder;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.RegisterUserUseCase.Command;
import com.kartier.application.port.in.RegisterUserUseCase.Result;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.exception.UserAlreadyExistsException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Non figée volontairement : l'absence de règle de robustesse du mot de passe (#35).
 */
class RegisterUserServiceTest {

    private final FakePasswordEncoder encodeur = new FakePasswordEncoder();
    private InMemoryUserStore users;
    private List<User> jetonsEmisPour;
    private RegisterUserService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        jetonsEmisPour = new ArrayList<>();
        service = new RegisterUserService(users, users, user -> {
            jetonsEmisPour.add(user);
            return "jeton-" + user.getId();
        }, encodeur);
    }

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("le compte est créé actif, avec le rôle demandé et le mot de passe haché")
    void creeLeCompte(UserRole role) {
        service.execute(commande("awa@example.test", role));

        assertThat(users.enregistres()).singleElement().satisfies(u -> {
            assertThat(u.getNom()).isEqualTo("Awa Cliente");
            assertThat(u.getEmail()).isEqualTo("awa@example.test");
            assertThat(u.getTelephone()).isEqualTo("0700000002");
            assertThat(u.getRole()).isEqualTo(role);
            assertThat(u.isActif()).isTrue();
            assertThat(u.getPassword()).isNotEqualTo("secret123-conforme");
            assertThat(encodeur.matches("secret123-conforme", u.getPassword())).isTrue();
        });
    }

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("chaque champ du compte créé : non vérifié (seul un administrateur vérifie), sans photo ni quartier ; "
        + "identifiant et dates attribués à l'enregistrement")
    void chaqueChampDuCompteCree(UserRole role) {
        service.execute(commande("awa@example.test", role));

        assertThat(users.enregistres()).singleElement()
            .usingRecursiveComparison()
            .ignoringFields("id")
            .isEqualTo(User.builder()
                .nom("Awa Cliente")
                .email("awa@example.test")
                .telephone("0700000002")
                .password(encodeur.encode("secret123-conforme"))
                .role(role)
                .actif(true)
                .build());
    }

    @Test
    @DisplayName("renvoie le jeton et l'identifiant du compte enregistré")
    void renvoieLeJetonDuCompteEnregistre() {
        Result resultat = service.execute(commande("awa@example.test", UserRole.CLIENT));

        User enregistre = users.enregistres().get(0);
        assertThat(jetonsEmisPour).singleElement().isSameAs(enregistre);
        assertThat(resultat.token()).isEqualTo("jeton-" + enregistre.getId());
        assertThat(resultat.userId()).isEqualTo(enregistre.getId().toString());
        assertThat(resultat.nom()).isEqualTo("Awa Cliente");
        assertThat(resultat.email()).isEqualTo("awa@example.test");
        assertThat(resultat.role()).isEqualTo(UserRole.CLIENT);
    }

    @Test
    @DisplayName("email déjà utilisé : refus, rien n'est enregistré et aucun jeton n'est émis")
    void emailDejaUtilise() {
        users.existe(Utilisateurs.client(UUID.randomUUID()));

        assertThatThrownBy(() -> service.execute(commande("awa@example.test", UserRole.CLIENT)))
            .isInstanceOf(UserAlreadyExistsException.class);
        assertThat(users.enregistres()).isEmpty();
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("rôle ADMIN : refus quel que soit l'appelant, rien n'est enregistré et aucun jeton n'est émis (#20)")
    void administrateurRefuse() {
        assertThatThrownBy(() -> service.execute(commande("pirate@example.test", UserRole.ADMIN)))
            .isInstanceOf(RoleInscriptionInterditException.class)
            .hasMessageContaining("ADMIN");
        assertThat(users.enregistres()).isEmpty();
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("rôle absent : refus, rien n'est enregistré")
    void roleAbsentRefuse() {
        assertThatThrownBy(() -> service.execute(commande("awa@example.test", null)))
            .isInstanceOf(RoleInscriptionInterditException.class);
        assertThat(users.enregistres()).isEmpty();
        assertThat(jetonsEmisPour).isEmpty();
    }

    @Test
    @DisplayName("le rôle est contrôlé avant l'email : une tentative ADMIN n'apprend pas si l'adresse existe")
    void roleControleAvantEmail() {
        users.existe(Utilisateurs.client(UUID.randomUUID()));

        assertThatThrownBy(() -> service.execute(commande("awa@example.test", UserRole.ADMIN)))
            .isInstanceOf(RoleInscriptionInterditException.class);
    }

    private static Command commande(String email, UserRole role) {
        return new Command("Awa Cliente", email, "0700000002", "secret123-conforme", role);
    }
}

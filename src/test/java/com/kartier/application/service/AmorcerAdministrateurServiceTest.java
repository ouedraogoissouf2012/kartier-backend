package com.kartier.application.service;

import com.kartier.application.fake.FakePasswordEncoder;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.AmorcerAdministrateurUseCase.Command;
import com.kartier.application.port.in.AmorcerAdministrateurUseCase.Resultat;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Amorçage de l'administrateur hors migration (#23) : crée l'admin, ou réactive un admin verrouillé
 * par V12 ; n'écrase jamais le mot de passe d'un admin actif et ne promeut jamais un compte existant.
 */
class AmorcerAdministrateurServiceTest {

    private static final String EMAIL = "admin@kartier.com";
    private static final String MOT_DE_PASSE = "Une-phrase-de-passe-longue";

    private final FakePasswordEncoder encodeur = new FakePasswordEncoder();
    private InMemoryUserStore users;
    private AmorcerAdministrateurService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new AmorcerAdministrateurService(users, users, users, encodeur);
    }

    @Test
    @DisplayName("aucun compte avec cet email : un administrateur actif est créé, mot de passe haché")
    void creeLAdministrateur() {
        assertThat(service.execute(new Command(EMAIL, MOT_DE_PASSE))).isEqualTo(Resultat.CREE);

        assertThat(users.enregistres()).singleElement().satisfies(admin -> {
            assertThat(admin.getEmail()).isEqualTo(EMAIL);
            assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
            assertThat(admin.isActif()).isTrue();
            assertThat(admin.getPassword()).isNotEqualTo(MOT_DE_PASSE);
            assertThat(encodeur.matches(MOT_DE_PASSE, admin.getPassword())).isTrue();
        });
    }

    @Test
    @DisplayName("admin verrouillé (désactivé par V12) : réactivé avec le nouveau mot de passe, rien d'autre ne change")
    void reactiveLAdministrateurVerrouille() {
        UUID id = UUID.randomUUID();
        User verrouille = Utilisateurs.admin(id).toBuilder().email(EMAIL).actif(false).password("!verrouille").build();
        users.existe(verrouille);

        assertThat(service.execute(new Command(EMAIL, MOT_DE_PASSE))).isEqualTo(Resultat.REACTIVE);

        User reactive = users.findById(id).orElseThrow();
        assertThat(reactive.isActif()).isTrue();
        assertThat(encodeur.matches(MOT_DE_PASSE, reactive.getPassword())).isTrue();
        assertThat(reactive).usingRecursiveComparison().ignoringFields("actif", "password").isEqualTo(verrouille);
        assertThat(users.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("admin déjà actif : rien n'est modifié, son mot de passe n'est jamais écrasé au démarrage")
    void administrateurActifIntouche() {
        User actif = Utilisateurs.admin(UUID.randomUUID()).toBuilder().email(EMAIL).build();
        users.existe(actif);

        assertThat(service.execute(new Command(EMAIL, MOT_DE_PASSE))).isEqualTo(Resultat.DEJA_ACTIF);

        assertThat(users.misesAJour()).isEmpty();
        assertThat(users.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("l'email désigne un compte qui n'est pas administrateur : refus, aucune promotion")
    void pasDePromotion() {
        users.existe(Utilisateurs.client(UUID.randomUUID()).toBuilder().email(EMAIL).build());

        assertThatThrownBy(() -> service.execute(new Command(EMAIL, MOT_DE_PASSE)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("n'est pas administrateur");
        assertThat(users.misesAJour()).isEmpty();
        assertThat(users.enregistres()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"onze-caract"})
    @DisplayName("mot de passe absent ou de moins de 12 caractères : refus, rien n'est enregistré")
    void motDePasseTropFaible(String motDePasse) {
        assertThatThrownBy(() -> service.execute(new Command(EMAIL, motDePasse)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("12");
        assertThat(users.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("un mot de passe d'exactement 12 caractères est accepté")
    void douzeCaracteres() {
        assertThat(service.execute(new Command(EMAIL, "douze-caract"))).isEqualTo(Resultat.CREE);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("email absent : refus")
    void emailAbsent(String email) {
        assertThatThrownBy(() -> service.execute(new Command(email, MOT_DE_PASSE)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(users.enregistres()).isEmpty();
    }
}

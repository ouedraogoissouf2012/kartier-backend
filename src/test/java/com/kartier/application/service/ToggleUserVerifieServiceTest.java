package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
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

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Comportement repris à l'identique de l'ancien {@code AdminController#toggleVerifie} : aucune
 * restriction de rôle n'est ajoutée ici (le contrôle d'accès relève de #24). L'erreur « introuvable »
 * reste une 500 tant que #28 n'a pas défini la réponse HTTP.
 */
class ToggleUserVerifieServiceTest {

    private static final UUID ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private InMemoryUserStore users;
    private ToggleUserVerifieService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new ToggleUserVerifieService(users, users);
    }

    @Test
    @DisplayName("un prestataire non vérifié devient vérifié")
    void verifieUnPrestataire() {
        users.existe(prestataire(false));

        User resultat = service.execute(ID);

        assertThat(resultat.isVerifie()).isTrue();
        assertThat(users.findById(ID)).get().extracting(User::isVerifie).isEqualTo(true);
    }

    @Test
    @DisplayName("un prestataire vérifié perd sa vérification")
    void retireLaVerification() {
        users.existe(prestataire(true));

        User resultat = service.execute(ID);

        assertThat(resultat.isVerifie()).isFalse();
        assertThat(users.findById(ID)).get().extracting(User::isVerifie).isEqualTo(false);
    }

    @Test
    @DisplayName("le changement passe par le port de mise à jour, une seule fois, et c'est son résultat qui est renvoyé")
    void enregistreParLePortDeMiseAJour() {
        users.existe(prestataire(false));

        User resultat = service.execute(ID);

        assertThat(users.misesAJour()).singleElement().isSameAs(resultat);
    }

    @ParameterizedTest(name = "actif={0}, vérifié={1}")
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    @DisplayName("seule la vérification change : activation, identité, quartier et dates sont conservés (#26)")
    void conserveLesAutresChamps(boolean actif, boolean verifie) {
        users.existe(prestataire(actif, verifie));

        User resultat = service.execute(ID);

        assertThat(resultat.isVerifie()).isEqualTo(!verifie);
        assertThat(users.findById(ID)).get()
            .usingRecursiveComparison()
            .ignoringFields("verifie")
            .isEqualTo(prestataire(actif, verifie));
    }

    @Test
    @DisplayName("deux bascules rendent le compte strictement identique à l'original")
    void deuxBasculesRendentLOriginal() {
        users.existe(prestataire(true, true));

        service.execute(ID);
        service.execute(ID);

        assertThat(users.findById(ID)).get().usingRecursiveComparison().isEqualTo(prestataire(true, true));
    }

    @Test
    @DisplayName("utilisateur introuvable : 404 typé, sans l'identifiant dans le message, rien n'est enregistré (#28)")
    void utilisateurIntrouvable() {
        assertThatThrownBy(() -> service.execute(ID))
            .isExactlyInstanceOf(UtilisateurIntrouvableException.class)
            .hasMessage("Utilisateur introuvable")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.UTILISATEUR_INTROUVABLE);

        assertThat(users.misesAJour()).isEmpty();
    }

    private static User prestataire(boolean verifie) {
        return prestataire(true, verifie);
    }

    /** Construit à chaque appel une nouvelle instance, pour comparer à une référence non partagée. */
    private static User prestataire(boolean actif, boolean verifie) {
        return User.builder()
            .id(ID)
            .nom("Awa Traoré")
            .email("awa@example.test")
            .telephone("0505050505")
            .password("$2a$10$empreinte")
            .role(UserRole.PRESTATAIRE)
            .photoUrl("https://cdn.example.test/awa.jpg")
            .quartierId(UUID.fromString("44444444-4444-4444-4444-444444444444"))
            .actif(actif)
            .verifie(verifie)
            .createdAt(LocalDateTime.of(2026, 2, 3, 10, 0))
            .updatedAt(LocalDateTime.of(2026, 5, 6, 11, 0))
            .build();
    }
}

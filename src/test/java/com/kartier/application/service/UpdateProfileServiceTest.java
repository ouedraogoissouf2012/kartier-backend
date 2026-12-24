package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.UpdateProfileUseCase.Command;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ce service perd aujourd'hui « vérifié », la date de création et la date de mise à jour (#26) :
 * ces champs sont exclus des comparaisons ci-dessous pour ne pas figer le défaut.
 */
class UpdateProfileServiceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID NOUVEAU_QUARTIER = UUID.randomUUID();

    private InMemoryUserStore users;
    private UpdateProfileService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new UpdateProfileService(users, users);
        users.existe(Utilisateurs.prestataire(ID));
    }

    @Test
    @DisplayName("les champs fournis remplacent les anciens")
    void remplaceLesChampsFournis() {
        User resultat = service.execute(new Command(ID, "Yao K.", "0102030405", "https://cdn.example.test/neuf.jpg", NOUVEAU_QUARTIER));

        assertThat(resultat.getNom()).isEqualTo("Yao K.");
        assertThat(resultat.getTelephone()).isEqualTo("0102030405");
        assertThat(resultat.getPhotoUrl()).isEqualTo("https://cdn.example.test/neuf.jpg");
        assertThat(resultat.getQuartierId()).isEqualTo(NOUVEAU_QUARTIER);
        assertThat(users.misesAJour()).singleElement().isSameAs(resultat);
    }

    @Test
    @DisplayName("les champs non fournis gardent leur valeur")
    void conserveLesChampsNonFournis() {
        User resultat = service.execute(new Command(ID, null, null, null, null));

        assertThat(resultat)
            .usingRecursiveComparison()
            .ignoringFields("verifie", "createdAt", "updatedAt")
            .isEqualTo(Utilisateurs.prestataire(ID));
    }

    @Test
    @DisplayName("email, mot de passe, rôle et activation ne sont jamais modifiés par le profil")
    void neModifiePasLesChampsProteges() {
        User resultat = service.execute(new Command(ID, "Yao K.", "0102030405", null, NOUVEAU_QUARTIER));
        User avant = Utilisateurs.prestataire(ID);

        assertThat(resultat.getId()).isEqualTo(ID);
        assertThat(resultat.getEmail()).isEqualTo(avant.getEmail());
        assertThat(resultat.getPassword()).isEqualTo(avant.getPassword());
        assertThat(resultat.getRole()).isEqualTo(avant.getRole());
        assertThat(resultat.isActif()).isEqualTo(avant.isActif());
    }

    @Test
    @DisplayName("utilisateur introuvable : erreur explicite, rien n'est enregistré")
    void introuvable() {
        UUID inconnu = UUID.randomUUID();

        assertThatThrownBy(() -> service.execute(new Command(inconnu, "x", null, null, null)))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("introuvable");
        assertThat(users.misesAJour()).isEmpty();
    }
}

package com.kartier.application.service;

import com.kartier.application.fake.InMemoryQuartiers;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.UpdateProfileUseCase.Command;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.QuartierInconnuException;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Modification du profil par son titulaire ({@code PUT /users/me}). Un champ absent de la commande garde sa valeur ;
 * tout ce que le profil ne vise pas (email, mot de passe, rôle, activation, vérification, dates) est conservé à
 * l'identique : le service perdait « vérifié », la date de création et la date de mise à jour (#26).
 */
class UpdateProfileServiceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID NOUVEAU_QUARTIER = UUID.randomUUID();
    /** Les seuls champs qu'une modification du profil peut changer. */
    private static final String[] CHAMPS_DU_PROFIL = {"nom", "telephone", "photoUrl", "quartierId"};

    private InMemoryUserStore users;
    private InMemoryQuartiers quartiers;
    private UpdateProfileService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        quartiers = new InMemoryQuartiers();
        quartiers.ajouter(NOUVEAU_QUARTIER);
        service = new UpdateProfileService(users, users, quartiers);
    }

    @Test
    @DisplayName("les champs fournis remplacent les anciens")
    void remplaceLesChampsFournis() {
        users.existe(prestataire(true, true));

        User resultat = service.execute(new Command(ID, "Yao K.", "0102030405", "https://cdn.example.test/neuf.jpg", NOUVEAU_QUARTIER));

        assertThat(resultat.getNom()).isEqualTo("Yao K.");
        assertThat(resultat.getTelephone()).isEqualTo("0102030405");
        assertThat(resultat.getPhotoUrl()).isEqualTo("https://cdn.example.test/neuf.jpg");
        assertThat(resultat.getQuartierId()).isEqualTo(NOUVEAU_QUARTIER);
        assertThat(users.misesAJour()).singleElement().isSameAs(resultat);
    }

    @ParameterizedTest(name = "actif={0}, vérifié={1}")
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    @DisplayName("tout ce que le profil ne vise pas est conservé, quel que soit l'état du compte (#26)")
    void conserveTousLesChampsNonVises(boolean actif, boolean verifie) {
        users.existe(prestataire(actif, verifie));

        service.execute(new Command(ID, "Yao K.", "0102030405", "https://cdn.example.test/neuf.jpg", NOUVEAU_QUARTIER));

        assertThat(users.findById(ID)).get()
            .usingRecursiveComparison()
            .ignoringFields(CHAMPS_DU_PROFIL)
            .isEqualTo(prestataire(actif, verifie));
    }

    @ParameterizedTest(name = "actif={0}, vérifié={1}")
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    @DisplayName("aucun champ fourni : l'utilisateur est enregistré strictement inchangé")
    void conserveLesChampsNonFournis(boolean actif, boolean verifie) {
        users.existe(prestataire(actif, verifie));

        User resultat = service.execute(new Command(ID, null, null, null, null));

        assertThat(resultat).usingRecursiveComparison().isEqualTo(prestataire(actif, verifie));
        assertThat(users.findById(ID)).get().usingRecursiveComparison().isEqualTo(prestataire(actif, verifie));
    }

    @Test
    @DisplayName("utilisateur introuvable (compte du jeton disparu) : 404 typé, rien n'est enregistré (#28)")
    void introuvable() {
        UUID inconnu = UUID.randomUUID();

        assertThatThrownBy(() -> service.execute(new Command(inconnu, "x", null, null, null)))
            .isExactlyInstanceOf(UtilisateurIntrouvableException.class)
            .hasMessage("Utilisateur introuvable")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.UTILISATEUR_INTROUVABLE);
        assertThat(users.misesAJour()).isEmpty();
    }

    @Test
    @DisplayName("quartier inconnu : saisie invalide typée (400), rien n'est enregistré (500 avant #28)")
    void quartierInconnu() {
        users.existe(prestataire(true, true));
        UUID inconnu = UUID.randomUUID();

        assertThatThrownBy(() -> service.execute(new Command(ID, "Yao K.", null, null, inconnu)))
            .isExactlyInstanceOf(QuartierInconnuException.class)
            .hasMessage("Quartier inconnu : choisissez un quartier de la liste")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.QUARTIER_INCONNU);
        assertThat(users.misesAJour()).isEmpty();
        assertThat(quartiers.verifications()).containsExactly(inconnu);
    }

    @Test
    @DisplayName("sans quartier dans la commande : aucune vérification, le quartier actuel est conservé")
    void sansQuartier() {
        users.existe(prestataire(true, true));

        service.execute(new Command(ID, "Yao K.", null, null, null));

        assertThat(quartiers.verifications()).isEmpty();
        assertThat(users.misesAJour()).hasSize(1);
    }

    @Test
    @DisplayName("compte inconnu et quartier inconnu : le compte est contrôlé d'abord (404), le quartier n'est pas lu")
    void compteAvantQuartier() {
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), null, null, null, UUID.randomUUID())))
            .isExactlyInstanceOf(UtilisateurIntrouvableException.class);
        assertThat(quartiers.verifications()).isEmpty();
    }

    /** Une nouvelle instance à chaque appel : la comparaison ne peut pas porter sur un objet partagé avec le service. */
    private static User prestataire(boolean actif, boolean verifie) {
        return Utilisateurs.prestataire(ID).toBuilder().actif(actif).verifie(verifie).build();
    }
}

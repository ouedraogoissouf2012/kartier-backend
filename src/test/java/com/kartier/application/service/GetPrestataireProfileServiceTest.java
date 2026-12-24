package com.kartier.application.service;

import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetPrestataireProfileServiceTest {

    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryUserStore users;
    private InMemoryProfileStore profils;
    private GetPrestataireProfileService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        profils = new InMemoryProfileStore();
        service = new GetPrestataireProfileService(users, profils);
    }

    @Test
    @DisplayName("le profil réunit l'identité, le quartier, les services et les évaluations du prestataire")
    void assembleLeProfil() {
        User yao = Utilisateurs.prestataire(PRESTATAIRE);
        users.existe(yao);
        profils.quartier(yao.getQuartierId(), "Cocody, Abidjan");
        ServiceOffert plomberie = serviceOffert(PRESTATAIRE);
        profils.existe(plomberie);
        profils.existe(serviceOffert(UUID.randomUUID()));
        Evaluation quatre = evaluation(PRESTATAIRE, 4);
        Evaluation cinq = evaluation(PRESTATAIRE, 5);
        profils.existe(quatre);
        profils.existe(cinq);
        profils.existe(evaluation(UUID.randomUUID(), 1));

        PrestataireProfile profil = service.execute(PRESTATAIRE);

        assertThat(profil.getId()).isEqualTo(PRESTATAIRE);
        assertThat(profil.getNom()).isEqualTo(yao.getNom());
        assertThat(profil.getEmail()).isEqualTo(yao.getEmail());
        assertThat(profil.getTelephone()).isEqualTo(yao.getTelephone());
        assertThat(profil.getPhotoUrl()).isEqualTo(yao.getPhotoUrl());
        assertThat(profil.getQuartierNom()).isEqualTo("Cocody, Abidjan");
        assertThat(profil.getServices()).containsExactly(plomberie);
        assertThat(profil.getEvaluations()).containsExactlyInAnyOrder(quatre, cinq);
        assertThat(profil.getNoteMoyenne()).isEqualTo(4.5);
        assertThat(profil.getNbEvaluations()).isEqualTo(2);
    }

    @Test
    @DisplayName("sans quartier renseigné : pas de nom de quartier")
    void sansQuartier() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().quartierId(null).build());

        assertThat(service.execute(PRESTATAIRE).getQuartierNom()).isNull();
    }

    @Test
    @DisplayName("sans évaluation : note moyenne absente et compteur à zéro")
    void sansEvaluation() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));

        PrestataireProfile profil = service.execute(PRESTATAIRE);

        assertThat(profil.getNoteMoyenne()).isNull();
        assertThat(profil.getNbEvaluations()).isZero();
        assertThat(profil.getEvaluations()).isEmpty();
    }

    @Test
    @DisplayName("utilisateur introuvable : erreur explicite")
    void introuvable() {
        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("introuvable");
    }

    private static ServiceOffert serviceOffert(UUID prestataire) {
        return ServiceOffert.builder()
            .id(UUID.randomUUID())
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Réparation de fuite")
            .disponible(true)
            .build();
    }

    private static Evaluation evaluation(UUID evalue, int note) {
        return Evaluation.builder()
            .id(UUID.randomUUID())
            .evaluateurId(UUID.randomUUID())
            .evalueId(evalue)
            .note(note)
            .build();
    }
}

package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetPrestataireProfileServiceTest {

    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 21, 8, 0);

    private InMemoryUserStore users;
    private InMemoryProfileStore profils;
    private InMemoryCertificationStore certifications;
    private GetPrestataireProfileService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        profils = new InMemoryProfileStore();
        certifications = new InMemoryCertificationStore();
        service = new GetPrestataireProfileService(users, profils, certifications, new HorlogeDeTest(MAINTENANT));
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
    @DisplayName("double aveugle (#7) : une note pas encore révélée n'est ni listée, ni comptée, ni dans la moyenne")
    void noteNonReveleeInvisible() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        Evaluation revelee = evaluation(PRESTATAIRE, 4);
        profils.existe(revelee);
        profils.existe(evaluation(PRESTATAIRE, 1).toBuilder().revealedAt(MAINTENANT.plusSeconds(1)).build());
        profils.existe(evaluation(PRESTATAIRE, 1).toBuilder().revealedAt(MAINTENANT.plusHours(72)).build());

        PrestataireProfile profil = service.execute(PRESTATAIRE);

        assertThat(profil.getEvaluations()).containsExactly(revelee);
        assertThat(profil.getNbEvaluations()).isEqualTo(1);
        assertThat(profil.getNoteMoyenne()).isEqualTo(4.0);
    }

    @Test
    @DisplayName("double aveugle (#7) : une note révélée à l'instant même de la lecture est visible")
    void noteReveleeALInstant() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        Evaluation aLInstant = evaluation(PRESTATAIRE, 2).toBuilder().revealedAt(MAINTENANT).build();
        profils.existe(aLInstant);

        PrestataireProfile profil = service.execute(PRESTATAIRE);

        assertThat(profil.getEvaluations()).containsExactly(aLInstant);
        assertThat(profil.getNbEvaluations()).isEqualTo(1);
        assertThat(profil.getNoteMoyenne()).isEqualTo(2.0);
    }

    @Test
    @DisplayName("double aveugle (#7) : seules des notes non révélées, le profil se lit comme sans évaluation")
    void seulementDesNotesNonRevelees() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        profils.existe(evaluation(PRESTATAIRE, 5).toBuilder().revealedAt(MAINTENANT.plusMinutes(1)).build());

        PrestataireProfile profil = service.execute(PRESTATAIRE);

        assertThat(profil.getEvaluations()).isEmpty();
        assertThat(profil.getNbEvaluations()).isZero();
        assertThat(profil.getNoteMoyenne()).isNull();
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
    @DisplayName("utilisateur introuvable : 404 typé (#28 ; partie « 500 » de #81)")
    void introuvable() {
        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isExactlyInstanceOf(UtilisateurIntrouvableException.class)
            .hasMessage("Utilisateur introuvable")
            .extracting(erreur -> ((RefusMetierException) erreur).getCode()).isEqualTo(CodeRefus.UTILISATEUR_INTROUVABLE);
    }

    @Test
    @DisplayName("sans dossier de badge, le profil n'en porte pas (#38)")
    void sansBadge() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));

        assertThat(service.execute(PRESTATAIRE).isCertifie()).isFalse();
    }

    @Test
    @DisplayName("un dossier certifie fait porter le badge au profil (#38)")
    void avecBadge() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.CERTIFIEE).demandeeLe(MAINTENANT.minusDays(40))
            .decideeLe(MAINTENANT.minusDays(35)).decideePar(UUID.randomUUID()).build());

        assertThat(service.execute(PRESTATAIRE).isCertifie()).isTrue();
    }

    /**
     * Un compte peut être « vérifié » (users.verifie, basculé à la main) sans avoir jamais obtenu le badge : le profil ne
     * doit pas le montrer, sinon le badge ne prouverait plus qu'un examen a eu lieu.
     */
    @Test
    @DisplayName("une demande en cours ne fait pas porter le badge, meme a un compte deja verifie (#38)")
    void demandeEnCoursSansBadge() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().verifie(true).build());
        certifications.existe(Certification.builder().prestataireId(PRESTATAIRE)
            .statut(StatutCertification.DEMANDEE).demandeeLe(MAINTENANT.minusDays(2)).build());

        assertThat(service.execute(PRESTATAIRE).isCertifie()).isFalse();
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

    /** Évaluation révélée la veille de la lecture. */
    private static Evaluation evaluation(UUID evalue, int note) {
        return Evaluation.builder()
            .id(UUID.randomUUID())
            .evaluateurId(UUID.randomUUID())
            .evalueId(evalue)
            .note(note)
            .createdAt(MAINTENANT.minusDays(3))
            .revealedAt(MAINTENANT.minusDays(1))
            .build();
    }
}

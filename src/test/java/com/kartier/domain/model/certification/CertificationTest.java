package com.kartier.domain.model.certification;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.exception.DecisionCertificationInvalideException;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cycle de vie du badge « Artisan Certifié Kartier » (#38) : demandé → en revue → certifié / refusé. Le dossier est
 * immuable : chaque transition rend un nouveau dossier, et chaque état atteint se projette en un événement
 * d'historique.
 */
class CertificationTest {

    private static final UUID PRESTATAIRE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ADMIN = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID AUTRE_ADMIN = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private static Eligibilite eligible() {
        return Eligibilite.evaluer(new DonneesEligibilite(true, MAINTENANT.minusDays(200),
            new StatistiquesEvaluations(20, 100)), MAINTENANT);
    }

    private static Eligibilite inEligible() {
        return Eligibilite.evaluer(new DonneesEligibilite(false, MAINTENANT.minusDays(200),
            new StatistiquesEvaluations(20, 100)), MAINTENANT);
    }

    private static Certification demandee() {
        return Certification.nonDemandee(PRESTATAIRE).demander(eligible(), MAINTENANT);
    }

    @Nested
    @DisplayName("demande du prestataire")
    class Demande {

        @Test
        @DisplayName("un prestataire qui remplit tout passe de non demandee a demandee")
        void premiereDemande() {
            Certification demande = Certification.nonDemandee(PRESTATAIRE).demander(eligible(), MAINTENANT);

            assertThat(demande.getStatut()).isEqualTo(StatutCertification.DEMANDEE);
            assertThat(demande.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(demande.getDemandeeLe()).isEqualTo(MAINTENANT);
            assertThat(demande.getPriseEnRevueLe()).isNull();
            assertThat(demande.getDecideeLe()).isNull();
            assertThat(demande.getMotifRefus()).isNull();
        }

        @Test
        @DisplayName("un critere manquant refuse la demande, et le refus nomme ce qui manque")
        void criteresNonRemplis() {
            Certification aucune = Certification.nonDemandee(PRESTATAIRE);

            assertThatThrownBy(() -> aucune.demander(inEligible(), MAINTENANT))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.CRITERES_CERTIFICATION_NON_REMPLIS)
                .hasMessageContaining(CritereCertification.KYC_VALIDE.libelle());
        }

        @Test
        @DisplayName("une demande pendant l'examen est refusee : l'administration en a deja une")
        void demandePendantLExamen() {
            Certification enCours = demandee();

            assertThatThrownBy(() -> enCours.demander(eligible(), MAINTENANT.plusDays(1)))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.CERTIFICATION_EN_COURS);
        }

        @Test
        @DisplayName("une demande d'un prestataire deja certifie est refusee : le badge est acquis")
        void demandeApresCertification() {
            Certification certifiee = demandee()
                .appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, null, MAINTENANT.plusDays(1));

            assertThatThrownBy(() -> certifiee.demander(eligible(), MAINTENANT.plusDays(2)))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.DEJA_CERTIFIE);
        }

        @Test
        @DisplayName("apres un refus, une nouvelle demande attend le delai : la veille non, le jour meme oui")
        void nouvelleDemandeApresRefus() {
            LocalDateTime refusLe = MAINTENANT.plusDays(1);
            Certification refusee = demandee()
                .appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Piece illisible", refusLe);
            LocalDateTime possibleLe = refusLe.plus(Certification.DELAI_NOUVELLE_DEMANDE);

            assertThatThrownBy(() -> refusee.demander(eligible(), possibleLe.minusSeconds(1)))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.NOUVELLE_DEMANDE_TROP_TOT);
            assertThat(refusee.demander(eligible(), possibleLe).getStatut()).isEqualTo(StatutCertification.DEMANDEE);
        }

        @Test
        @DisplayName("une nouvelle demande efface la decision precedente : aucun motif de refus ne traine")
        void nouvelleDemandeEffaceLaDecision() {
            Certification refusee = demandee()
                .appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Piece illisible", MAINTENANT);

            Certification reprise = refusee.demander(eligible(), MAINTENANT.plus(Certification.DELAI_NOUVELLE_DEMANDE));

            assertThat(reprise.getMotifRefus()).isNull();
            assertThat(reprise.getDecideeLe()).isNull();
            assertThat(reprise.getDecideePar()).isNull();
            assertThat(reprise.getPriseEnRevueLe()).isNull();
            assertThat(reprise.getPriseEnRevuePar()).isNull();
        }

        @Test
        @DisplayName("la date d'une nouvelle demande possible n'existe qu'apres un refus")
        void prochaineDemandePossible() {
            LocalDateTime refusLe = MAINTENANT.plusDays(1);
            Certification refusee = demandee()
                .appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Piece illisible", refusLe);

            assertThat(refusee.prochaineDemandePossibleLe())
                .contains(refusLe.plus(Certification.DELAI_NOUVELLE_DEMANDE));
            assertThat(Certification.nonDemandee(PRESTATAIRE).prochaineDemandePossibleLe()).isEmpty();
            assertThat(demandee().prochaineDemandePossibleLe()).isEmpty();
        }
    }

    @Nested
    @DisplayName("prise en revue et decision de l'administration")
    class DecisionAdmin {

        @Test
        @DisplayName("un administrateur prend une demande en revue : l'auteur et la date sont conserves")
        void priseEnRevue() {
            LocalDateTime revueLe = MAINTENANT.plusHours(2);

            Certification enRevue = demandee().appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, revueLe);

            assertThat(enRevue.getStatut()).isEqualTo(StatutCertification.EN_REVUE);
            assertThat(enRevue.getPriseEnRevuePar()).isEqualTo(ADMIN);
            assertThat(enRevue.getPriseEnRevueLe()).isEqualTo(revueLe);
            assertThat(enRevue.getDemandeeLe()).as("la date de la demande ne bouge pas").isEqualTo(MAINTENANT);
        }

        @Test
        @DisplayName("la certification peut etre prononcee directement, sans passer par la revue")
        void certificationDirecte() {
            Certification certifiee = demandee()
                .appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, null, MAINTENANT.plusDays(1));

            assertThat(certifiee.getStatut()).isEqualTo(StatutCertification.CERTIFIEE);
            assertThat(certifiee.getDecideePar()).isEqualTo(ADMIN);
            assertThat(certifiee.getPriseEnRevueLe()).isNull();
            assertThat(certifiee.getMotifRefus()).isNull();
        }

        @Test
        @DisplayName("un dossier en revue se decide, par un autre administrateur que celui qui l'a pris")
        void decisionApresRevue() {
            Certification enRevue = demandee()
                .appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, MAINTENANT.plusHours(1));

            Certification refusee = enRevue.appliquerDecisionAdmin(StatutCertification.REFUSEE, AUTRE_ADMIN,
                "Les references fournies ne sont pas verifiables", MAINTENANT.plusDays(1));

            assertThat(refusee.getPriseEnRevuePar()).as("qui a pris le dossier reste lisible").isEqualTo(ADMIN);
            assertThat(refusee.getDecideePar()).isEqualTo(AUTRE_ADMIN);
            assertThat(refusee.getMotifRefus()).isEqualTo("Les references fournies ne sont pas verifiables");
        }

        @Test
        @DisplayName("un refus sans motif est refuse : le prestataire doit savoir pourquoi")
        void refusSansMotif() {
            Certification demande = demandee();

            assertThatThrownBy(() -> demande.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "  ", MAINTENANT))
                .isInstanceOf(DecisionCertificationInvalideException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.DECISION_CERTIFICATION_INVALIDE);
        }

        @Test
        @DisplayName("un motif sur une certification est refuse : il ne serait jamais lu")
        void motifSurUneCertification() {
            Certification demande = demandee();

            assertThatThrownBy(() -> demande.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, "Bravo", MAINTENANT))
                .isInstanceOf(DecisionCertificationInvalideException.class);
        }

        @Test
        @DisplayName("le motif est nettoye de ses espaces de bordure, et borne en longueur")
        void motifNettoyeEtBorne() {
            Certification demande = demandee();

            assertThat(demande.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "  Anciennete trop faible  ",
                MAINTENANT).getMotifRefus()).isEqualTo("Anciennete trop faible");
            assertThatThrownBy(() -> demande.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN,
                "x".repeat(Certification.MOTIF_LONGUEUR_MAX + 1), MAINTENANT))
                .isInstanceOf(DecisionCertificationInvalideException.class);
        }

        @Test
        @DisplayName("un motif qui porte un caractere de controle est refuse : il est affiche au prestataire")
        void motifAvecCaractereDeControle() {
            Certification demande = demandee();

            assertThatThrownBy(() -> demande.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN,
                "Piece\u0000illisible", MAINTENANT))
                .isInstanceOf(DecisionCertificationInvalideException.class);
            assertThat(demande.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Piece illisible.\nA refaire.",
                MAINTENANT).getMotifRefus()).as("un saut de ligne met en forme, il n'est pas interdit")
                .isEqualTo("Piece illisible.\nA refaire.");
        }

        @ParameterizedTest
        @EnumSource(value = StatutCertification.class, names = {"NON_DEMANDEE", "DEMANDEE"})
        @DisplayName("un administrateur ne prononce ni non demandee ni demandee")
        void ciblesQuiNeSontPasDeSonRessort(StatutCertification cible) {
            Certification demande = demandee();

            assertThatThrownBy(() -> demande.appliquerDecisionAdmin(cible, ADMIN, null, MAINTENANT))
                .isInstanceOf(DecisionCertificationInvalideException.class);
        }

        @Test
        @DisplayName("un dossier deja decide ne se redecide pas, et un dossier sans demande ne se decide pas")
        void dossierQuiNAttendPasDeDecision() {
            Certification certifiee = demandee()
                .appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, null, MAINTENANT.plusDays(1));
            Certification aucune = Certification.nonDemandee(PRESTATAIRE);

            assertThatThrownBy(() -> certifiee.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Trop tard",
                MAINTENANT.plusDays(2)))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_CERTIFICATION_IMPOSSIBLE);
            assertThatThrownBy(() -> aucune.appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, null, MAINTENANT))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_CERTIFICATION_IMPOSSIBLE);
        }

        @Test
        @DisplayName("un dossier deja en revue ne se reprend pas en revue : la deuxieme prise serait invisible")
        void repriseEnRevue() {
            Certification enRevue = demandee()
                .appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, MAINTENANT.plusHours(1));

            assertThatThrownBy(() -> enRevue.appliquerDecisionAdmin(StatutCertification.EN_REVUE, AUTRE_ADMIN, null,
                MAINTENANT.plusHours(2)))
                .isInstanceOf(ConflitCertificationException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_CERTIFICATION_IMPOSSIBLE);
        }
    }

    @Nested
    @DisplayName("projection en evenement d'historique")
    class Historique {

        @Test
        @DisplayName("une demande se journalise au nom du prestataire lui-meme")
        void evenementDUneDemande() {
            EvenementCertification evenement = demandee().evenementCourant();

            assertThat(evenement.statut()).isEqualTo(StatutCertification.DEMANDEE);
            assertThat(evenement.auteurId()).isEqualTo(PRESTATAIRE);
            assertThat(evenement.survenuLe()).isEqualTo(MAINTENANT);
            assertThat(evenement.motif()).isNull();
        }

        @Test
        @DisplayName("une prise en revue se journalise au nom de l'administrateur qui l'a prise")
        void evenementDUnePriseEnRevue() {
            LocalDateTime revueLe = MAINTENANT.plusHours(3);

            EvenementCertification evenement = demandee()
                .appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, revueLe).evenementCourant();

            assertThat(evenement.statut()).isEqualTo(StatutCertification.EN_REVUE);
            assertThat(evenement.auteurId()).isEqualTo(ADMIN);
            assertThat(evenement.survenuLe()).isEqualTo(revueLe);
        }

        @Test
        @DisplayName("un refus se journalise avec son motif, une certification sans motif")
        void evenementDUneDecision() {
            LocalDateTime decideLe = MAINTENANT.plusDays(1);

            EvenementCertification refus = demandee()
                .appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN, "Anciennete insuffisante", decideLe)
                .evenementCourant();
            EvenementCertification certification = demandee()
                .appliquerDecisionAdmin(StatutCertification.CERTIFIEE, ADMIN, null, decideLe).evenementCourant();

            assertThat(refus.statut()).isEqualTo(StatutCertification.REFUSEE);
            assertThat(refus.auteurId()).isEqualTo(ADMIN);
            assertThat(refus.motif()).isEqualTo("Anciennete insuffisante");
            assertThat(certification.motif()).isNull();
            assertThat(certification.survenuLe()).isEqualTo(decideLe);
        }

        @Test
        @DisplayName("un dossier sans demande n'a rien a journaliser")
        void aucunEvenementSansDemande() {
            Certification aucune = Certification.nonDemandee(PRESTATAIRE);

            assertThatThrownBy(aucune::evenementCourant).isInstanceOf(IllegalStateException.class);
        }

        @Test
        @DisplayName("l'evenement journalise designe le meme prestataire que le dossier")
        void evenementDuMemePrestataire() {
            assertThat(demandee().evenementCourant().prestataireId()).isEqualTo(PRESTATAIRE);
        }
    }

    @Test
    @DisplayName("les dates sont tronquees a la microseconde : ce qui est rendu est ce qui sera relu")
    void datesTronqueesCommeEnBase() {
        LocalDateTime tropPrecis = LocalDateTime.of(2027, 1, 2, 10, 0, 0, 123_456_789);

        Certification demande = Certification.nonDemandee(PRESTATAIRE)
            .demander(Eligibilite.evaluer(new DonneesEligibilite(true, tropPrecis.minusDays(200),
                new StatistiquesEvaluations(20, 100)), tropPrecis), tropPrecis);

        assertThat(demande.getDemandeeLe()).isEqualTo(tropPrecis.truncatedTo(ChronoUnit.MICROS));
    }

    /**
     * {@code toBuilder} recopie le dossier : un champ ajouté et oublié ici ferait disparaître sa valeur à la première
     * transition, sans qu'aucun autre test ne le voie. La réflexion compare les champs un à un plutôt que de faire
     * confiance à une relecture.
     */
    @Test
    @DisplayName("toBuilder recopie tous les champs du dossier, y compris ceux ajoutes plus tard")
    void toBuilderRecopieTout() throws IllegalAccessException {
        Certification refusee = demandee()
            .appliquerDecisionAdmin(StatutCertification.EN_REVUE, ADMIN, null, MAINTENANT.plusHours(1))
            .appliquerDecisionAdmin(StatutCertification.REFUSEE, AUTRE_ADMIN, "Motif", MAINTENANT.plusDays(1));

        Certification copie = refusee.toBuilder().build();

        List<Field> champs = Arrays.stream(Certification.class.getDeclaredFields())
            .filter(champ -> !champ.isSynthetic() && !Modifier.isStatic(champ.getModifiers()))
            .toList();
        assertThat(champs).as("champs du dossier").isNotEmpty();
        for (Field champ : champs) {
            champ.setAccessible(true);
            assertThat(champ.get(copie)).as("champ %s recopie", champ.getName()).isEqualTo(champ.get(refusee));
        }
    }
}

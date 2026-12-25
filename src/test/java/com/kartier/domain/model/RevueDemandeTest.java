package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.exception.EvaluationInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Revue en double aveugle d'une demande (#7) et règles d'évaluation (#25). Le délai de 72 h court à partir de
 * la clôture de la demande ; une note est révélée à la seconde note, ou au plus tard à l'échéance.
 */
class RevueDemandeTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

    /** Clôture de la demande : date de son passage à TERMINEE, statut définitif. */
    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime ECHEANCE = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final LocalDateTime PENDANT = LocalDateTime.of(2026, 12, 21, 8, 0);
    private static final LocalDateTime SECONDE_NOTE = LocalDateTime.of(2026, 12, 22, 18, 30);

    @Nested
    @DisplayName("échéance : clôture de la demande + 72 h")
    class Echeance {

        @Test
        @DisplayName("délai de 72 heures exactement")
        void delai() {
            assertThat(RevueDemande.DELAI_REVELATION).isEqualTo(Duration.ofHours(72));
        }

        @Test
        @DisplayName("demande terminée : 72 h après sa clôture")
        void terminee() {
            assertThat(revue().echeance()).contains(ECHEANCE);
        }

        @ParameterizedTest(name = "demande {0} : pas d'échéance")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "ANNULEE"})
        @DisplayName("demande non terminée : pas d'échéance")
        void nonTerminee(StatutDemande statut) {
            assertThat(new RevueDemande(demande(statut), List.of()).echeance()).isEmpty();
        }
    }

    @Nested
    @DisplayName("soumettre(evaluateurId, note, commentaire, maintenant) : refus")
    class Refus {

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(StatutDemande.class)
        @DisplayName("étranger à la demande : accès refusé, quel que soit le statut, avant tout autre contrôle")
        void intrus(StatutDemande statut) {
            RevueDemande revue = new RevueDemande(demande(statut), List.of());

            assertThatThrownBy(() -> revue.soumettre(INTRUS, 0, null, ECHEANCE.plusDays(9)))
                .isInstanceOf(AccesDemandeRefuseException.class)
                .hasMessage("Vous ne participez pas à cette demande");
        }

        @ParameterizedTest(name = "note {0}")
        @ValueSource(ints = {0, 6, -1, Integer.MIN_VALUE, Integer.MAX_VALUE})
        @DisplayName("note hors de 1 à 5 : invalide")
        void noteHorsBornes(int note) {
            assertThatThrownBy(() -> revue().soumettre(CLIENT, note, null, PENDANT))
                .isInstanceOf(EvaluationInvalideException.class)
                .hasMessage("La note doit être comprise entre 1 et 5");
        }

        @Test
        @DisplayName("commentaire de plus de 500 caractères (après suppression des espaces de bord) : invalide")
        void commentaireTropLong() {
            String trop = "a".repeat(RevueDemande.COMMENTAIRE_LONGUEUR_MAX + 1);

            assertThatThrownBy(() -> revue().soumettre(CLIENT, 4, trop, PENDANT))
                .isInstanceOf(EvaluationInvalideException.class)
                .hasMessage("Le commentaire ne peut pas dépasser 500 caractères");
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "ANNULEE"})
        @DisplayName("demande non terminée : conflit, même pour un participant (#25)")
        void demandeNonTerminee(StatutDemande statut) {
            RevueDemande revue = new RevueDemande(demande(statut), List.of());

            assertConflit(() -> revue.soumettre(CLIENT, 4, null, PENDANT), Motif.DEMANDE_NON_TERMINEE);
            assertConflit(() -> revue.soumettre(PRESTATAIRE, 4, null, PENDANT), Motif.DEMANDE_NON_TERMINEE);
        }

        @Test
        @DisplayName("une seule note par participant et par demande : la seconde du même participant est refusée")
        void dejaSoumise() {
            RevueDemande revue = revue(noteDuClient(ECHEANCE));

            assertConflit(() -> revue.soumettre(CLIENT, 1, "je change d'avis", PENDANT), Motif.DEJA_SOUMISE);
        }

        @Test
        @DisplayName("double note refusée même après la révélation des deux notes")
        void dejaSoumiseApresRevelation() {
            RevueDemande revue = revue(noteDuClient(SECONDE_NOTE), noteDuPrestataire(SECONDE_NOTE));

            assertConflit(() -> revue.soumettre(PRESTATAIRE, 5, null, SECONDE_NOTE.plusMinutes(1)), Motif.DEJA_SOUMISE);
        }

        @Test
        @DisplayName("à l'échéance exacte : délai écoulé")
        void aLEcheance() {
            assertConflit(() -> revue().soumettre(CLIENT, 4, null, ECHEANCE), Motif.DELAI_DEPASSE);
        }

        @Test
        @DisplayName("après l'échéance : délai écoulé, même si l'autre partie n'a pas noté")
        void apresLEcheance() {
            assertConflit(() -> revue().soumettre(PRESTATAIRE, 4, null, ECHEANCE.plusDays(40)), Motif.DELAI_DEPASSE);
        }

        @Test
        @DisplayName("après l'échéance, la note révélée de l'autre partie ne peut plus recevoir de réponse")
        void pasDeRepresailles() {
            RevueDemande revue = revue(noteDuClient(ECHEANCE));

            assertConflit(() -> revue.soumettre(PRESTATAIRE, 1, null, ECHEANCE.plusSeconds(1)), Motif.DELAI_DEPASSE);
        }

        @Test
        @DisplayName("note de l'autre partie déjà visible avant l'échéance (données incohérentes) : plus de note possible")
        void noteDeLAutreDejaVisible() {
            RevueDemande revue = revue(noteDuClient(PENDANT.minusHours(1)));

            assertConflit(() -> revue.soumettre(PRESTATAIRE, 1, null, PENDANT), Motif.DELAI_DEPASSE);
        }

        @Test
        @DisplayName("demande sans prestataire (compte supprimé) : aucune autre partie à évaluer")
        void sansAutrePartie() {
            RevueDemande revue = new RevueDemande(terminee().toBuilder().prestataireId(null).build(), List.of());

            assertConflit(() -> revue.soumettre(CLIENT, 4, null, PENDANT), Motif.AUCUNE_AUTRE_PARTIE);
        }

        @Test
        @DisplayName("même personne client et prestataire : on ne s'évalue pas soi-même")
        void soiMeme() {
            RevueDemande revue = new RevueDemande(terminee().toBuilder().prestataireId(CLIENT).build(), List.of());

            assertConflit(() -> revue.soumettre(CLIENT, 5, null, PENDANT), Motif.AUCUNE_AUTRE_PARTIE);
        }
    }

    @Nested
    @DisplayName("soumettre(evaluateurId, note, commentaire, maintenant) : acceptée")
    class Acceptee {

        @Test
        @DisplayName("première note, du client : il évalue le prestataire ; révélation prévue à l'échéance")
        void premiereNoteDuClient() {
            SoumissionEvaluation soumission = revue().soumettre(CLIENT, 4, "Travail soigné", PENDANT);

            Evaluation nouvelle = soumission.nouvelle();
            assertThat(nouvelle.getId()).isNull();
            assertThat(nouvelle.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(nouvelle.getEvaluateurId()).isEqualTo(CLIENT);
            assertThat(nouvelle.getEvalueId()).isEqualTo(PRESTATAIRE);
            assertThat(nouvelle.getNote()).isEqualTo(4);
            assertThat(nouvelle.getCommentaire()).isEqualTo("Travail soigné");
            assertThat(nouvelle.getCreatedAt()).isEqualTo(PENDANT);
            assertThat(nouvelle.getRevealedAt()).isEqualTo(ECHEANCE);
            assertThat(soumission.autreRevelee()).isEmpty();
        }

        @Test
        @DisplayName("première note, du prestataire : il évalue le client ; révélation prévue à l'échéance")
        void premiereNoteDuPrestataire() {
            SoumissionEvaluation soumission = revue().soumettre(PRESTATAIRE, 2, null, PENDANT);

            assertThat(soumission.nouvelle().getEvaluateurId()).isEqualTo(PRESTATAIRE);
            assertThat(soumission.nouvelle().getEvalueId()).isEqualTo(CLIENT);
            assertThat(soumission.nouvelle().getRevealedAt()).isEqualTo(ECHEANCE);
            assertThat(soumission.autreRevelee()).isEmpty();
        }

        @Test
        @DisplayName("seconde note : les deux notes sont révélées à l'instant de la seconde")
        void secondeNote() {
            Evaluation duPrestataire = noteDuPrestataire(ECHEANCE);

            SoumissionEvaluation soumission = revue(duPrestataire).soumettre(CLIENT, 5, null, SECONDE_NOTE);

            assertThat(soumission.nouvelle().getEvalueId()).isEqualTo(PRESTATAIRE);
            assertThat(soumission.nouvelle().getRevealedAt()).isEqualTo(SECONDE_NOTE);
            assertThat(soumission.autreRevelee()).hasValueSatisfying(autre -> {
                assertThat(autre.getRevealedAt()).isEqualTo(SECONDE_NOTE);
                assertThat(autre).usingRecursiveComparison().ignoringFields("revealedAt").isEqualTo(duPrestataire);
            });
            assertThat(duPrestataire.getRevealedAt()).as("l'évaluation chargée n'est pas modifiée").isEqualTo(ECHEANCE);
        }

        @Test
        @DisplayName("une seconde avant l'échéance : encore acceptée")
        void justeAvantLEcheance() {
            SoumissionEvaluation soumission = revue().soumettre(CLIENT, 3, null, ECHEANCE.minusSeconds(1));

            assertThat(soumission.nouvelle().getRevealedAt()).isEqualTo(ECHEANCE);
        }

        @ParameterizedTest(name = "note {0}")
        @ValueSource(ints = {1, 5})
        @DisplayName("notes extrêmes 1 et 5 : acceptées")
        void bornes(int note) {
            assertThat(revue().soumettre(CLIENT, note, null, PENDANT).nouvelle().getNote()).isEqualTo(note);
        }

        @Test
        @DisplayName("commentaire : espaces de bord retirés, 500 caractères acceptés, vide ou blanc enregistré comme absent")
        void commentaire() {
            String limite = "b".repeat(RevueDemande.COMMENTAIRE_LONGUEUR_MAX);

            assertThat(revue().soumettre(CLIENT, 4, "  Ponctuel  ", PENDANT).nouvelle().getCommentaire()).isEqualTo("Ponctuel");
            assertThat(revue().soumettre(CLIENT, 4, "  " + limite + " ", PENDANT).nouvelle().getCommentaire()).isEqualTo(limite);
            assertThat(revue().soumettre(CLIENT, 4, "   ", PENDANT).nouvelle().getCommentaire()).isNull();
            assertThat(revue().soumettre(CLIENT, 4, null, PENDANT).nouvelle().getCommentaire()).isNull();
        }
    }

    /** Les quatre cas de #7 : aucune note, client seul, prestataire seul, les deux. */
    @Nested
    @DisplayName("vuePour(userId, maintenant) : les quatre cas")
    class QuatreCas {

        @Test
        @DisplayName("aucune note : chacun peut noter jusqu'à l'échéance, puis la revue est close sans note")
        void aucune() {
            RevueDemande revue = revue();

            assertVue(revue.vuePour(CLIENT, PENDANT), ParticipantDemande.CLIENT, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(PRESTATAIRE, PENDANT), ParticipantDemande.PRESTATAIRE, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(CLIENT, ECHEANCE), ParticipantDemande.CLIENT, StatutRevue.CLOSE, null, null);
            assertVue(revue.vuePour(PRESTATAIRE, ECHEANCE), ParticipantDemande.PRESTATAIRE, StatutRevue.CLOSE, null, null);
        }

        @Test
        @DisplayName("client seul : sa note reste cachée au prestataire jusqu'à l'échéance, puis lui est révélée")
        void clientSeul() {
            Evaluation duClient = noteDuClient(ECHEANCE);
            RevueDemande revue = revue(duClient);

            assertVue(revue.vuePour(CLIENT, PENDANT), ParticipantDemande.CLIENT, StatutRevue.EN_ATTENTE, duClient, null);
            assertVue(revue.vuePour(PRESTATAIRE, PENDANT), ParticipantDemande.PRESTATAIRE, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(PRESTATAIRE, ECHEANCE.minusSeconds(1)), ParticipantDemande.PRESTATAIRE, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(PRESTATAIRE, ECHEANCE), ParticipantDemande.PRESTATAIRE, StatutRevue.REVELEE, null, duClient);
            assertVue(revue.vuePour(CLIENT, ECHEANCE), ParticipantDemande.CLIENT, StatutRevue.CLOSE, duClient, null);
        }

        @Test
        @DisplayName("prestataire seul : sa note reste cachée au client jusqu'à l'échéance, puis lui est révélée")
        void prestataireSeul() {
            Evaluation duPrestataire = noteDuPrestataire(ECHEANCE);
            RevueDemande revue = revue(duPrestataire);

            assertVue(revue.vuePour(PRESTATAIRE, PENDANT), ParticipantDemande.PRESTATAIRE, StatutRevue.EN_ATTENTE, duPrestataire, null);
            assertVue(revue.vuePour(CLIENT, PENDANT), ParticipantDemande.CLIENT, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(CLIENT, ECHEANCE.minusSeconds(1)), ParticipantDemande.CLIENT, StatutRevue.A_NOTER, null, null);
            assertVue(revue.vuePour(CLIENT, ECHEANCE), ParticipantDemande.CLIENT, StatutRevue.REVELEE, null, duPrestataire);
            assertVue(revue.vuePour(PRESTATAIRE, ECHEANCE), ParticipantDemande.PRESTATAIRE, StatutRevue.CLOSE, duPrestataire, null);
        }

        @Test
        @DisplayName("les deux : chacun voit la note de l'autre dès la seconde note, et après l'échéance")
        void lesDeux() {
            Evaluation duClient = noteDuClient(SECONDE_NOTE);
            Evaluation duPrestataire = noteDuPrestataire(SECONDE_NOTE);
            RevueDemande revue = revue(duClient, duPrestataire);

            assertVue(revue.vuePour(CLIENT, SECONDE_NOTE), ParticipantDemande.CLIENT, StatutRevue.REVELEE, duClient, duPrestataire);
            assertVue(revue.vuePour(PRESTATAIRE, SECONDE_NOTE), ParticipantDemande.PRESTATAIRE, StatutRevue.REVELEE, duPrestataire, duClient);
            assertVue(revue.vuePour(CLIENT, ECHEANCE.plusDays(3)), ParticipantDemande.CLIENT, StatutRevue.REVELEE, duClient, duPrestataire);
        }
    }

    @Nested
    @DisplayName("vuePour(userId, maintenant) : autres situations")
    class AutresVues {

        @Test
        @DisplayName("étranger à la demande : accès refusé")
        void intrus() {
            assertThatThrownBy(() -> revue(noteDuClient(ECHEANCE)).vuePour(INTRUS, PENDANT))
                .isInstanceOf(AccesDemandeRefuseException.class);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "ANNULEE"})
        @DisplayName("demande non terminée : non évaluable, sans échéance")
        void nonTerminee(StatutDemande statut) {
            VueRevue vue = new RevueDemande(demande(statut), List.of()).vuePour(PRESTATAIRE, PENDANT);

            assertThat(vue.statut()).isEqualTo(StatutRevue.NON_EVALUABLE);
            assertThat(vue.echeance()).isNull();
            assertThat(vue.role()).isEqualTo(ParticipantDemande.PRESTATAIRE);
        }

        @Test
        @DisplayName("demande terminée sans autre partie : non évaluable")
        void sansAutrePartie() {
            RevueDemande revue = new RevueDemande(terminee().toBuilder().prestataireId(null).build(), List.of());

            assertThat(revue.vuePour(CLIENT, PENDANT).statut()).isEqualTo(StatutRevue.NON_EVALUABLE);
        }

        @Test
        @DisplayName("la vue porte l'identifiant de la demande et son échéance")
        void identifiantEtEcheance() {
            VueRevue vue = revue().vuePour(CLIENT, PENDANT);

            assertThat(vue.demandeId()).isEqualTo(DEMANDE);
            assertThat(vue.echeance()).isEqualTo(ECHEANCE);
        }
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("une évaluation d'une autre demande est refusée")
        void evaluationDUneAutreDemande() {
            Evaluation ailleurs = noteDuClient(ECHEANCE).toBuilder().demandeId(UUID.randomUUID()).build();

            assertThatThrownBy(() -> revue(ailleurs))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("deux évaluations du même participant sont refusées")
        void doublon() {
            assertThatThrownBy(() -> revue(noteDuClient(ECHEANCE), noteDuClient(ECHEANCE)))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("demande terminée sans date de clôture : donnée incohérente, refusée")
        void termineeSansDate() {
            Demande sansDate = terminee().toBuilder().updatedAt(null).build();

            assertThatThrownBy(() -> new RevueDemande(sansDate, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static void assertConflit(org.assertj.core.api.ThrowableAssert.ThrowingCallable appel, Motif motif) {
        assertThatThrownBy(appel)
            .isInstanceOfSatisfying(ConflitEvaluationException.class, e -> assertThat(e.getMotif()).isEqualTo(motif))
            .hasMessage(motif.message());
    }

    private static void assertVue(VueRevue vue, ParticipantDemande role, StatutRevue statut,
                                  Evaluation noteDonnee, Evaluation noteRecue) {
        assertThat(vue.role()).as("rôle").isEqualTo(role);
        assertThat(vue.statut()).as("statut").isEqualTo(statut);
        assertThat(vue.noteDonnee()).as("note donnée").isEqualTo(noteDonnee);
        assertThat(vue.noteRecue()).as("note reçue").isEqualTo(noteRecue);
        assertThat(vue.echeance()).as("échéance").isEqualTo(ECHEANCE);
    }

    private static RevueDemande revue(Evaluation... evaluations) {
        return new RevueDemande(terminee(), List.of(evaluations));
    }

    private static Evaluation noteDuClient(LocalDateTime revelation) {
        return note(CLIENT, PRESTATAIRE, 4, "Ponctuel et soigneux", revelation);
    }

    private static Evaluation noteDuPrestataire(LocalDateTime revelation) {
        return note(PRESTATAIRE, CLIENT, 2, "Client absent au rendez-vous", revelation);
    }

    private static Evaluation note(UUID evaluateur, UUID evalue, int note, String commentaire, LocalDateTime revelation) {
        return Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .evaluateurId(evaluateur)
            .evalueId(evalue)
            .note(note)
            .commentaire(commentaire)
            .createdAt(PENDANT.minusHours(2))
            .revealedAt(revelation)
            .build();
    }

    private static Demande terminee() {
        return demande(StatutDemande.TERMINEE);
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build();
    }
}

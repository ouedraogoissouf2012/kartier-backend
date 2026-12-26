package com.kartier.domain.exception;

import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.sequestre.StatutSequestre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Codes stables et messages présentables des refus du domaine (#28) : chaque motif a son code, et aucun message destiné à
 * l'utilisateur ne contient le nom technique d'un statut (« ANNULEE », « APPROVED »…).
 */
class CodesRefusTest {

    /** Tous les noms techniques de statuts : aucun ne doit apparaître dans un message destiné à l'utilisateur. */
    private static final List<String> NOMS_TECHNIQUES = Stream.of(StatutDemande.values(), StatutDevis.values(),
            StatutKyc.values(), StatutLitige.values(), StatutSequestre.values())
        .flatMap(Arrays::stream)
        .map(Enum::name)
        .toList();

    @Nested
    @DisplayName("un code par motif")
    class CodeParMotif {

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
            "DEMANDE_NON_TERMINEE, DEMANDE_NON_TERMINEE", "AUCUNE_AUTRE_PARTIE, AUCUNE_AUTRE_PARTIE",
            "DEJA_SOUMISE, EVALUATION_DEJA_SOUMISE", "DELAI_DEPASSE, DELAI_EVALUATION_DEPASSE"})
        @DisplayName("évaluation : chaque motif a son code, le message reste celui du motif")
        void evaluation(ConflitEvaluationException.Motif motif, CodeRefus code) {
            ConflitEvaluationException refus = new ConflitEvaluationException(motif);

            assertThat(refus.getCode()).isEqualTo(code);
            assertThat(refus.getMessage()).isEqualTo(motif.message());
            assertThat(refus).isInstanceOf(ConflitException.class);
        }

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
            "DEMANDE_NON_ACCEPTEE, DEMANDE_NON_ACCEPTEE", "AUCUNE_AUTRE_PARTIE, AUCUNE_AUTRE_PARTIE",
            "DELAI_DE_SIGNALEMENT_DEPASSE, DELAI_DE_SIGNALEMENT_DEPASSE", "LITIGE_EN_COURS, LITIGE_EN_COURS",
            "LITIGE_DEJA_TRANCHE, LITIGE_DEJA_TRANCHE", "DESISTEMENT_DEFINITIF, DESISTEMENT_DEFINITIF",
            "TRANSITION_IMPOSSIBLE, TRANSITION_LITIGE_IMPOSSIBLE", "DELAI_NON_ECOULE, DELAI_NON_ECOULE",
            "MODIFICATION_CONCURRENTE, MODIFICATION_CONCURRENTE"})
        @DisplayName("litige : chaque motif a son code")
        void litige(ConflitLitigeException.Motif motif, CodeRefus code) {
            ConflitLitigeException refus = new ConflitLitigeException(motif, "message");

            assertThat(refus.getCode()).isEqualTo(code);
            assertThat(refus.getMotif()).isEqualTo(motif);
            assertThat(refus).isInstanceOf(ConflitException.class);
        }

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
            "PAIEMENT_NON_RECU, PAIEMENT_NON_RECU", "DEJA_REGLE, FONDS_DEJA_REGLES",
            "PRESTATION_NON_TERMINEE, DEMANDE_NON_TERMINEE", "LITIGE_EN_COURS, LITIGE_EN_COURS",
            "DECISION_A_APPLIQUER, DECISION_A_APPLIQUER", "MONTANT_NON_CONFORME, MONTANT_NON_CONFORME",
            "ENCAISSEMENT_EN_DOUBLE, ENCAISSEMENT_EN_DOUBLE", "SEQUESTRE_EXISTANT, SEQUESTRE_EXISTANT",
            "MODIFICATION_CONCURRENTE, MODIFICATION_CONCURRENTE"})
        @DisplayName("séquestre : chaque motif a son code")
        void sequestre(ConflitSequestreException.Motif motif, CodeRefus code) {
            ConflitSequestreException refus = new ConflitSequestreException(motif, "message");

            assertThat(refus.getCode()).isEqualTo(code);
            assertThat(refus.getMotif()).isEqualTo(motif);
            assertThat(refus).isInstanceOf(ConflitException.class);
        }

        @Test
        @DisplayName("devis : un code par cas, la concurrence est une modification concurrente")
        void devis() {
            assertThat(ConflitDevisException.expire("02/01/2027 à 10:00").getCode()).isEqualTo(CodeRefus.DEVIS_EXPIRE);
            assertThat(ConflitDevisException.clos(StatutDevis.REFUSE, "accepté").getCode()).isEqualTo(CodeRefus.DEVIS_CLOS);
            assertThat(ConflitDevisException.dejaAccepte().getCode()).isEqualTo(CodeRefus.DEVIS_DEJA_ACCEPTE);
            assertThat(ConflitDevisException.demandeClose(StatutDemande.ANNULEE).getCode()).isEqualTo(CodeRefus.DEMANDE_CLOSE);
            assertThat(ConflitDevisException.devisModifie().getCode()).isEqualTo(CodeRefus.MODIFICATION_CONCURRENTE);
            assertThat(ConflitDevisException.autreDevisPropose().getCode()).isEqualTo(CodeRefus.MODIFICATION_CONCURRENTE);
        }

        @Test
        @DisplayName("KYC : un code par cas, la concurrence est une modification concurrente")
        void kyc() {
            assertThat(ConflitKycException.examenEnCours().getCode()).isEqualTo(CodeRefus.KYC_EN_COURS_D_EXAMEN);
            assertThat(ConflitKycException.identiteDejaVerifiee().getCode()).isEqualTo(CodeRefus.IDENTITE_DEJA_VERIFIEE);
            assertThat(ConflitKycException.dejaDecide(StatutKyc.REJECTED).getCode()).isEqualTo(CodeRefus.DOSSIER_KYC_DEJA_DECIDE);
            assertThat(ConflitKycException.dossierModifie().getCode()).isEqualTo(CodeRefus.MODIFICATION_CONCURRENTE);
            assertThat(ConflitKycException.soumissionConcurrente().getCode()).isEqualTo(CodeRefus.MODIFICATION_CONCURRENTE);
        }

        @Test
        @DisplayName("accès : refus ordinaire ACCES_REFUSE, compte désactivé COMPTE_DESACTIVE")
        void acces() {
            assertThat(AccesDemandeRefuseException.demandeInaccessible().getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
            assertThat(new AccesDemandeRefuseException("refus").getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
            assertThat(AccesDemandeRefuseException.compteDesactive().getCode()).isEqualTo(CodeRefus.COMPTE_DESACTIVE);
            assertThat(AccesKycRefuseException.compteDesactive().getCode()).isEqualTo(CodeRefus.COMPTE_DESACTIVE);
            assertThat(AccesServiceRefuseException.compteDesactive().getCode()).isEqualTo(CodeRefus.COMPTE_DESACTIVE);
            assertThat(AccesKycRefuseException.reserveAuxPrestataires().getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
            assertThat(AccesUtilisateurRefuseException.administrateurNonModifiable().getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        }

        @Test
        @DisplayName("taille : la pièce et le message vocal gardent chacun leur code, cas particuliers de leur saisie invalide")
        void tailles() {
            assertThat(new DocumentKycTropVolumineuxException().getCode()).isEqualTo(CodeRefus.DOCUMENT_KYC_TROP_VOLUMINEUX);
            assertThat(new DocumentKycTropVolumineuxException()).isInstanceOf(DocumentKycInvalideException.class);
            assertThat(DocumentKycInvalideException.vide().getCode()).isEqualTo(CodeRefus.DOCUMENT_KYC_INVALIDE);
            assertThat(new MessageVocalTropVolumineuxException().getCode()).isEqualTo(CodeRefus.MESSAGE_VOCAL_TROP_VOLUMINEUX);
            assertThat(new MessageVocalTropVolumineuxException()).isInstanceOf(MessageVocalInvalideException.class);
            assertThat(MessageVocalInvalideException.vide().getCode()).isEqualTo(CodeRefus.MESSAGE_VOCAL_INVALIDE);
        }
    }

    @Nested
    @DisplayName("messages présentables, sans nom de statut technique")
    class MessagesPresentables {

        @Test
        @DisplayName("transition de demande impossible : aucun des 20 couples (statut cible absent compris) ne nomme un statut technique")
        void transitionsDeDemande() {
            List<String> messages = new ArrayList<>();
            for (StatutDemande depart : StatutDemande.values()) {
                List<StatutDemande> cibles = new ArrayList<>(Arrays.asList(StatutDemande.values()));
                cibles.add(null);
                for (StatutDemande cible : cibles) {
                    TransitionStatutInvalideException refus = new TransitionStatutInvalideException(depart, cible);
                    assertThat(refus.getCode()).isEqualTo(CodeRefus.TRANSITION_STATUT_INVALIDE);
                    messages.add(refus.getMessage());
                }
            }

            assertThat(messages).hasSize(20).allSatisfy(CodesRefusTest::presentable);
        }

        @ParameterizedTest(name = "{0} → {1} : « {2} »")
        @CsvSource({
            "OUVERTE,  EN_COURS, Une demande ouverte ne peut pas être acceptée",
            "OUVERTE,  TERMINEE, Une demande ouverte ne peut pas être terminée",
            "EN_COURS, OUVERTE,  Une demande en cours ne peut pas être rouverte",
            "EN_COURS, ANNULEE,  Une demande en cours ne peut pas être annulée"})
        @DisplayName("transition depuis un statut non final : ce que la transition ferait de la demande, pour chaque cible")
        void participeDeChaqueCible(StatutDemande depart, StatutDemande cible, String message) {
            // OUVERTE → EN_COURS est permise par la machine d'états : le message reste défini si elle change.
            assertThat(new TransitionStatutInvalideException(depart, cible).getMessage()).isEqualTo(message);
        }

        @Test
        @DisplayName("transition réservée à l'autre participant : message lisible pour chaque acteur et chaque cible")
        void transitionsReservees() {
            for (ParticipantDemande acteur : ParticipantDemande.values()) {
                for (StatutDemande cible : StatutDemande.values()) {
                    presentable(AccesDemandeRefuseException.transitionReservee(acteur, cible).getMessage());
                }
            }
            assertThat(AccesDemandeRefuseException.transitionReservee(ParticipantDemande.CLIENT, StatutDemande.EN_COURS).getMessage())
                .isEqualTo("Le client de la demande ne peut pas l'accepter");
            assertThat(AccesDemandeRefuseException.transitionReservee(ParticipantDemande.CLIENT, StatutDemande.TERMINEE).getMessage())
                .isEqualTo("Le client de la demande ne peut pas la terminer");
        }

        @Test
        @DisplayName("refus qui citent un statut : devis, KYC, suivi, pour chaque statut")
        void refusQuiCitentUnStatut() {
            Stream.of(StatutDevis.values()).map(s -> ConflitDevisException.clos(s, "accepté").getMessage())
                .forEach(CodesRefusTest::presentable);
            Stream.of(StatutDemande.values()).map(s -> ConflitDevisException.demandeClose(s).getMessage())
                .forEach(CodesRefusTest::presentable);
            Stream.of(StatutKyc.values()).map(s -> ConflitKycException.dejaDecide(s).getMessage())
                .forEach(CodesRefusTest::presentable);
            Stream.of(StatutDemande.values()).map(s -> new ConflitSuiviException(s).getMessage())
                .forEach(CodesRefusTest::presentable);

            assertThat(ConflitDevisException.clos(StatutDevis.ACCEPTE, "refusé").getMessage())
                .isEqualTo("Ce devis a déjà été accepté : il ne peut plus être refusé");
            assertThat(ConflitDevisException.demandeClose(StatutDemande.TERMINEE).getMessage())
                .isEqualTo("Cette demande est terminée : elle n'accepte plus de devis");
            assertThat(ConflitKycException.dejaDecide(StatutKyc.APPROVED).getMessage())
                .isEqualTo("Ce dossier est validé : seul un dossier en attente peut être validé ou refusé");
        }

        @Test
        @DisplayName("libellés des statuts : un par valeur, distincts, en minuscules")
        void libelles() {
            verifierLibelles(StatutDemande.values(), StatutDemande::libelle);
            verifierLibelles(StatutDevis.values(), StatutDevis::libelle);
            verifierLibelles(StatutKyc.values(), StatutKyc::libelle);
            verifierLibelles(StatutLitige.values(), StatutLitige::libelle);
            verifierLibelles(StatutSequestre.values(), StatutSequestre::libelle);
        }

        private static <E extends Enum<E>> void verifierLibelles(E[] valeurs, Function<E, String> libelle) {
            List<String> libelles = Stream.of(valeurs).map(libelle).toList();
            assertThat(libelles).doesNotHaveDuplicates().allSatisfy(texte -> {
                assertThat(texte).isNotBlank().isEqualTo(texte.toLowerCase());
                presentable(texte);
            });
        }
    }

    private static void presentable(String message) {
        assertThat(message).isNotBlank().doesNotContain("null").doesNotContain("_");
        for (String nom : NOMS_TECHNIQUES) {
            assertThat(message).as("message « %s »", message).doesNotContainPattern("\\b" + nom + "\\b");
        }
    }
}

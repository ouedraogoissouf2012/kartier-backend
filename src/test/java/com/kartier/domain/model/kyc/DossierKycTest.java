package com.kartier.domain.model.kyc;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DecisionKycInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cycle de vie d'un dossier KYC (#8) : NOT_SUBMITTED ou REJECTED → PENDING par soumission du prestataire ;
 * PENDING → APPROVED ou REJECTED par un administrateur, un refus exigeant un motif. Toute autre transition est
 * refusée.
 */
class DossierKycTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final String NOUVELLE_CLE = "7e6d5c4b-3a29-4817-8f6e-5d4c3b2a1908";
    private static final LocalDateTime SOUMIS_LE = LocalDateTime.of(2026, 12, 20, 9, 30);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 21, 14, 0, 5, 123_456_789);

    @Test
    @DisplayName("un prestataire qui n'a rien soumis : NOT_SUBMITTED, sans document ni décision")
    void nonSoumis() {
        DossierKyc dossier = DossierKyc.nonSoumis(PRESTATAIRE);

        assertThat(dossier.getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(dossier.getStatut()).isEqualTo(StatutKyc.NOT_SUBMITTED);
        assertThat(dossier.aUnDocument()).isFalse();
        assertThat(dossier.getCleDocument()).isNull();
        assertThat(dossier.getTypeDocument()).isNull();
        assertThat(dossier.getSoumisLe()).isNull();
        assertThat(dossier.getDecideLe()).isNull();
        assertThat(dossier.getDecidePar()).isNull();
        assertThat(dossier.getMotifRefus()).isNull();
    }

    @Nested
    @DisplayName("soumettre(cle, type, maintenant)")
    class Soumettre {

        @Test
        @DisplayName("première soumission : PENDING, clé et type enregistrés, datée à la microseconde")
        void premiereSoumission() {
            DossierKyc soumis = DossierKyc.nonSoumis(PRESTATAIRE).soumettre(CLE, TypeDocumentKyc.PNG, MAINTENANT);

            assertThat(soumis.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(soumis.getStatut()).isEqualTo(StatutKyc.PENDING);
            assertThat(soumis.aUnDocument()).isTrue();
            assertThat(soumis.getCleDocument()).isEqualTo(CLE);
            assertThat(soumis.getTypeDocument()).isEqualTo(TypeDocumentKyc.PNG);
            assertThat(soumis.getSoumisLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
            assertThat(soumis.getDecideLe()).isNull();
            assertThat(soumis.getDecidePar()).isNull();
            assertThat(soumis.getMotifRefus()).isNull();
        }

        @Test
        @DisplayName("resoumission après refus : nouveau document, la décision précédente et son motif sont effacés")
        void resoumissionApresRefus() {
            DossierKyc refuse = dossier(StatutKyc.REJECTED);

            DossierKyc resoumis = refuse.soumettre(NOUVELLE_CLE, TypeDocumentKyc.PDF, MAINTENANT);

            assertThat(resoumis.getStatut()).isEqualTo(StatutKyc.PENDING);
            assertThat(resoumis.getCleDocument()).isEqualTo(NOUVELLE_CLE);
            assertThat(resoumis.getTypeDocument()).isEqualTo(TypeDocumentKyc.PDF);
            assertThat(resoumis.getSoumisLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
            assertThat(resoumis.getDecideLe()).isNull();
            assertThat(resoumis.getDecidePar()).isNull();
            assertThat(resoumis.getMotifRefus()).isNull();
            assertThat(refuse.getCleDocument()).as("instance d'origine inchangée").isEqualTo(CLE);
        }

        @Test
        @DisplayName("pendant l'examen : refusée (409), le document examiné reste figé")
        void pendantLExamen() {
            DossierKyc enAttente = dossier(StatutKyc.PENDING);

            assertThatThrownBy(() -> enAttente.soumettre(NOUVELLE_CLE, TypeDocumentKyc.PNG, MAINTENANT))
                .isInstanceOf(ConflitKycException.class)
                .hasMessage("Votre pièce d'identité est en cours d'examen : attendez la décision avant d'en soumettre une autre");
            assertThatThrownBy(enAttente::exigerSoumissionPossible).isInstanceOf(ConflitKycException.class);
        }

        @Test
        @DisplayName("identité déjà validée : refusée (409)")
        void dejaValidee() {
            DossierKyc valide = dossier(StatutKyc.APPROVED);

            assertThatThrownBy(() -> valide.soumettre(NOUVELLE_CLE, TypeDocumentKyc.PNG, MAINTENANT))
                .isInstanceOf(ConflitKycException.class)
                .hasMessage("Votre identité est déjà vérifiée : aucune nouvelle pièce n'est nécessaire");
            assertThatThrownBy(valide::exigerSoumissionPossible).isInstanceOf(ConflitKycException.class);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = StatutKyc.class, names = {"NOT_SUBMITTED", "REJECTED"})
        @DisplayName("exigerSoumissionPossible ne refuse ni un dossier vierge ni un dossier refusé")
        void soumissionPossible(StatutKyc statut) {
            DossierKyc dossier = statut == StatutKyc.NOT_SUBMITTED ? DossierKyc.nonSoumis(PRESTATAIRE) : dossier(statut);

            dossier.exigerSoumissionPossible();
        }

        @ParameterizedTest(name = "clé « {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("une soumission sans clé de document est une erreur de programmation")
        void cleObligatoire(String cle) {
            assertThatThrownBy(() -> DossierKyc.nonSoumis(PRESTATAIRE).soumettre(cle, TypeDocumentKyc.PNG, MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("une soumission sans type est une erreur de programmation")
        void typeObligatoire() {
            assertThatThrownBy(() -> DossierKyc.nonSoumis(PRESTATAIRE).soumettre(CLE, null, MAINTENANT))
                .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("decider(decision, admin, motif, maintenant)")
    class Decider {

        @Test
        @DisplayName("validation : APPROVED, décideur et date enregistrés, document conservé, aucun motif")
        void validation() {
            DossierKyc enAttente = dossier(StatutKyc.PENDING);

            DossierKyc valide = enAttente.decider(StatutKyc.APPROVED, ADMIN, null, MAINTENANT);

            assertThat(valide.getStatut()).isEqualTo(StatutKyc.APPROVED);
            assertThat(valide.getDecidePar()).isEqualTo(ADMIN);
            assertThat(valide.getDecideLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
            assertThat(valide.getMotifRefus()).isNull();
            assertThat(valide.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(valide.getCleDocument()).isEqualTo(CLE);
            assertThat(valide.getTypeDocument()).isEqualTo(TypeDocumentKyc.JPEG);
            assertThat(valide.getSoumisLe()).isEqualTo(SOUMIS_LE);
        }

        @Test
        @DisplayName("validation avec un motif vide ou blanc : acceptée, aucun motif enregistré")
        void validationMotifBlanc() {
            assertThat(dossier(StatutKyc.PENDING).decider(StatutKyc.APPROVED, ADMIN, "   ", MAINTENANT).getMotifRefus())
                .isNull();
        }

        @Test
        @DisplayName("validation accompagnée d'un motif : refusée (400), un motif n'accompagne qu'un refus")
        void validationAvecMotif() {
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(StatutKyc.APPROVED, ADMIN, "RAS", MAINTENANT))
                .isInstanceOf(DecisionKycInvalideException.class)
                .hasMessage("Un motif n'accompagne qu'un refus");
        }

        @Test
        @DisplayName("refus : REJECTED avec son motif (espaces de bord retirés), décideur et date")
        void refus() {
            DossierKyc refuse = dossier(StatutKyc.PENDING)
                .decider(StatutKyc.REJECTED, ADMIN, "  Photo floue : nom illisible\n  ", MAINTENANT);

            assertThat(refuse.getStatut()).isEqualTo(StatutKyc.REJECTED);
            assertThat(refuse.getMotifRefus()).isEqualTo("Photo floue : nom illisible");
            assertThat(refuse.getDecidePar()).isEqualTo(ADMIN);
            assertThat(refuse.getDecideLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
            assertThat(refuse.getCleDocument()).isEqualTo(CLE);
        }

        @ParameterizedTest(name = "motif « {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n\t"})
        @DisplayName("refus sans motif : refusé (400)")
        void refusSansMotif(String motif) {
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(StatutKyc.REJECTED, ADMIN, motif, MAINTENANT))
                .isInstanceOf(DecisionKycInvalideException.class)
                .hasMessage("Le motif est obligatoire pour refuser une pièce d'identité");
        }

        @Test
        @DisplayName("motif de 400 caractères : accepté ; 401 : refusé (400)")
        void longueurDuMotif() {
            assertThat(dossier(StatutKyc.PENDING).decider(StatutKyc.REJECTED, ADMIN, "a".repeat(400), MAINTENANT)
                .getMotifRefus()).hasSize(400);
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(StatutKyc.REJECTED, ADMIN, "a".repeat(401), MAINTENANT))
                .isInstanceOf(DecisionKycInvalideException.class)
                .hasMessage("Le motif dépasse 400 caractères (401)");
        }

        @Test
        @DisplayName("motif avec un caractère de contrôle (octet nul) : refusé (400)")
        void motifAvecCaractereDeControle() {
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(StatutKyc.REJECTED, ADMIN, "Photo\u0000floue", MAINTENANT))
                .isInstanceOf(DecisionKycInvalideException.class)
                .hasMessage("Le motif contient un caractère de contrôle non autorisé");
        }

        @ParameterizedTest(name = "décision {0}")
        @EnumSource(value = StatutKyc.class, names = {"NOT_SUBMITTED", "PENDING"})
        @DisplayName("une décision autre que APPROVED ou REJECTED : refusée (400)")
        void decisionInvalide(StatutKyc decision) {
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(decision, ADMIN, null, MAINTENANT))
                .isInstanceOf(DecisionKycInvalideException.class)
                .hasMessage("Décision invalide : APPROVED ou REJECTED attendu");
        }

        @ParameterizedTest(name = "dossier {0} → {1}")
        @CsvSource({
            "APPROVED, APPROVED", "APPROVED, REJECTED", "REJECTED, APPROVED", "REJECTED, REJECTED"})
        @DisplayName("seul un dossier en attente se décide : tout dossier déjà décidé est refusé (409)")
        void dossierDejaDecide(StatutKyc statut, StatutKyc decision) {
            DossierKyc decide = dossier(statut);

            assertThatThrownBy(() -> decide.decider(decision, ADMIN, "Motif", MAINTENANT))
                .isInstanceOf(ConflitKycException.class)
                .hasMessage("Ce dossier est " + statut.libelle() + " : seul un dossier en attente peut être validé ou refusé")
                .extracting(erreur -> ((ConflitKycException) erreur).getCode()).isEqualTo(CodeRefus.DOSSIER_KYC_DEJA_DECIDE);
        }

        @Test
        @DisplayName("un dossier jamais soumis ne se décide pas (409)")
        void dossierNonSoumis() {
            assertThatThrownBy(() -> DossierKyc.nonSoumis(PRESTATAIRE).decider(StatutKyc.APPROVED, ADMIN, null, MAINTENANT))
                .isInstanceOf(ConflitKycException.class);
        }

        @Test
        @DisplayName("une décision sans administrateur est une erreur de programmation")
        void administrateurObligatoire() {
            assertThatThrownBy(() -> dossier(StatutKyc.PENDING).decider(StatutKyc.APPROVED, null, null, MAINTENANT))
                .isInstanceOf(NullPointerException.class);
        }
    }

    @Test
    @DisplayName("toBuilder recopie chaque champ : aucun champ ajouté au dossier ne peut être oublié")
    void toBuilderRecopieChaqueChamp() throws IllegalAccessException {
        DossierKyc complet = DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.REJECTED)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PDF)
            .soumisLe(SOUMIS_LE)
            .decideLe(MAINTENANT)
            .decidePar(ADMIN)
            .motifRefus("Illisible")
            .build();

        DossierKyc copie = complet.toBuilder().build();

        for (Field champ : DossierKyc.class.getDeclaredFields()) {
            if (Modifier.isStatic(champ.getModifiers())) {
                continue;
            }
            champ.setAccessible(true);
            assertThat(champ.get(complet)).as("champ %s renseigné dans le test", champ.getName()).isNotNull();
            assertThat(champ.get(copie)).as("champ %s recopié", champ.getName()).isEqualTo(champ.get(complet));
        }
        assertThat(Arrays.stream(DossierKyc.class.getDeclaredFields()).filter(f -> !Modifier.isStatic(f.getModifiers())))
            .hasSize(8);
    }

    private static DossierKyc dossier(StatutKyc statut) {
        boolean decide = statut == StatutKyc.APPROVED || statut == StatutKyc.REJECTED;
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(statut)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.JPEG)
            .soumisLe(SOUMIS_LE)
            .decideLe(decide ? SOUMIS_LE.plusHours(2) : null)
            .decidePar(decide ? ADMIN : null)
            .motifRefus(statut == StatutKyc.REJECTED ? "Document expiré" : null)
            .build();
    }
}

package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.DevisInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Règles du devis (#49) : seul le prestataire de la demande propose, seul son client accepte ou refuse,
 * un devis accepté n'est plus modifiable, et un devis n'est acceptable que pendant sa durée de validité.
 */
class DevisTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID DEVIS = UUID.fromString("eeeeeeee-0000-0000-0000-000000000005");

    private static final LocalDateTime PROPOSE_LE = LocalDateTime.of(2026, 12, 1, 9, 30);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 10, 14, 0);

    @Test
    @DisplayName("la durée de validité d'un devis est de 30 jours")
    void dureeDeValidite() {
        assertThat(Devis.DUREE_VALIDITE).isEqualTo(Duration.ofDays(30));
    }

    @Nested
    @DisplayName("proposer(demande, auteur, montant, description, maintenant)")
    class Proposer {

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS"})
        @DisplayName("le prestataire de la demande propose : devis PROPOSE, valable 30 jours, sans identifiant ni clôture")
        void lePrestatairePropose(StatutDemande statutDemande) {
            Devis devis = Devis.proposer(demande(statutDemande), PRESTATAIRE, 25_000, "Remplacement du siphon", MAINTENANT);

            assertThat(devis.getId()).isNull();
            assertThat(devis.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(devis.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(devis.getMontantXof()).isEqualTo(25_000);
            assertThat(devis.getDescription()).isEqualTo("Remplacement du siphon");
            assertThat(devis.getStatut()).isEqualTo(StatutDevis.PROPOSE);
            assertThat(devis.getProposeLe()).isEqualTo(MAINTENANT);
            assertThat(devis.getExpireLe()).isEqualTo(MAINTENANT.plusDays(30));
            assertThat(devis.getClotureLe()).isNull();
        }

        @Test
        @DisplayName("un tiers est refusé comme si la demande n'existait pas")
        void tiersRefuse() {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), INTRUS, 25_000, "Travaux", MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Demande inaccessible");
        }

        @Test
        @DisplayName("le client de la demande ne peut pas proposer de devis")
        void clientRefuse() {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), CLIENT, 25_000, "Travaux", MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Seul le prestataire de la demande peut proposer un devis");
        }

        @Test
        @DisplayName("si la même personne est client et prestataire, elle n'a que les droits du client : pas d'auto-devis")
        void pasDAutoDevis() {
            Demande demande = demande(StatutDemande.OUVERTE).toBuilder().prestataireId(CLIENT).build();

            assertThatThrownBy(() -> Devis.proposer(demande, CLIENT, 25_000, "Travaux", MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Seul le prestataire de la demande peut proposer un devis");
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"TERMINEE", "ANNULEE"})
        @DisplayName("une demande terminée ou annulée n'accepte plus de devis")
        void demandeFermee(StatutDemande statutDemande) {
            assertThatThrownBy(() -> Devis.proposer(demande(statutDemande), PRESTATAIRE, 25_000, "Travaux", MAINTENANT))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessage("Cette demande est " + statutDemande.libelle() + " : elle n'accepte plus de devis")
                .extracting(erreur -> ((ConflitDevisException) erreur).getCode()).isEqualTo(CodeRefus.DEMANDE_CLOSE);
        }

        @Test
        @DisplayName("l'accès est contrôlé avant l'état de la demande et la saisie : un tiers n'apprend rien")
        void accesControleEnPremier() {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.ANNULEE), INTRUS, 0, " ", MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class);
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.ANNULEE), CLIENT, 0, " ", MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class);
        }

        @ParameterizedTest(name = "{0} FCFA")
        @ValueSource(longs = {1, 999, 10_000_000})
        @DisplayName("montants acceptés : de 1 à 10 000 000 FCFA inclus")
        void montantsAcceptes(long montant) {
            assertThat(Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, montant, "Travaux", MAINTENANT).getMontantXof())
                .isEqualTo(montant);
        }

        @ParameterizedTest(name = "{0} FCFA")
        @ValueSource(longs = {0, -1, -25_000, 10_000_001, Long.MAX_VALUE, Long.MIN_VALUE})
        @DisplayName("montant nul, négatif ou au-delà de la borne haute : refusé")
        void montantsRefuses(long montant) {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, montant, "Travaux", MAINTENANT))
                .isInstanceOf(DevisInvalideException.class)
                .hasMessageContaining("montant");
        }

        @Test
        @DisplayName("les bornes du montant sont celles annoncées")
        void bornesDuMontant() {
            assertThat(Devis.MONTANT_MIN_XOF).isEqualTo(1L);
            assertThat(Devis.MONTANT_MAX_XOF).isEqualTo(10_000_000L);
            assertThat(Devis.DESCRIPTION_LONGUEUR_MAX).isEqualTo(1000);
        }

        @ParameterizedTest(name = "description « {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        @DisplayName("description absente ou vide : refusée")
        void descriptionVide(String description) {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, description, MAINTENANT))
                .isInstanceOf(DevisInvalideException.class)
                .hasMessageContaining("description");
        }

        @Test
        @DisplayName("description : 1000 caractères acceptés, 1001 refusés, espaces de bord retirés avant le contrôle")
        void longueurDeLaDescription() {
            String mille = "a".repeat(1000);

            assertThat(Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, "  " + mille + "  ", MAINTENANT)
                .getDescription()).isEqualTo(mille);
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, mille + "b", MAINTENANT))
                .isInstanceOf(DevisInvalideException.class)
                .hasMessageContaining("1000");
        }

        @ParameterizedTest(name = "description {index}")
        @ValueSource(strings = {"Siphon\u0000joint", "Siphon\u0007", "\u001B[31mrouge", "fin\u007F", "Siphon\u0085"})
        @DisplayName("caractères de contrôle refusés (PostgreSQL refuserait l'octet nul : 500 au lieu de 400)")
        void caracteresDeControleRefuses(String description) {
            assertThatThrownBy(() -> Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, description, MAINTENANT))
                .isInstanceOf(DevisInvalideException.class)
                .hasMessageContaining("caractère");
        }

        @Test
        @DisplayName("sauts de ligne, retours chariot et tabulations restent permis dans une description")
        void sautsDeLigneEtTabulationsPermis() {
            String description = "Main d'oeuvre\r\n\t- siphon\n\t- joints";

            assertThat(Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, description, MAINTENANT)
                .getDescription()).isEqualTo(description);
        }

        @Test
        @DisplayName("les horodatages sont tronqués à la microseconde : ce qui est renvoyé est ce que la base relira")
        void horodatageALaMicroseconde() {
            LocalDateTime avecNanos = MAINTENANT.withNano(123_456_789);

            Devis devis = Devis.proposer(demande(StatutDemande.OUVERTE), PRESTATAIRE, 25_000, "Travaux", avecNanos);

            assertThat(devis.getProposeLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
            assertThat(devis.getExpireLe()).isEqualTo(MAINTENANT.withNano(123_456_000).plusDays(30));
        }
    }

    @Nested
    @DisplayName("accepter(demande, userId, maintenant)")
    class Accepter {

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS"})
        @DisplayName("le client accepte : nouveau devis ACCEPTE daté, le reste est inchangé, l'original aussi")
        void leClientAccepte(StatutDemande statutDemande) {
            Devis original = devis(StatutDevis.PROPOSE);

            Devis accepte = original.accepter(demande(statutDemande), CLIENT, MAINTENANT);

            assertThat(accepte).isNotSameAs(original);
            assertThat(accepte.getStatut()).isEqualTo(StatutDevis.ACCEPTE);
            assertThat(accepte.getClotureLe()).isEqualTo(MAINTENANT);
            assertThat(accepte).usingRecursiveComparison().ignoringFields("statut", "clotureLe").isEqualTo(original);
            assertThat(original.getStatut()).isEqualTo(StatutDevis.PROPOSE);
            assertThat(original.getClotureLe()).isNull();
        }

        @Test
        @DisplayName("un tiers est refusé comme si le devis n'existait pas")
        void tiersRefuse() {
            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).accepter(demande(StatutDemande.OUVERTE), INTRUS, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Devis inaccessible");
        }

        @Test
        @DisplayName("le prestataire ne peut pas accepter son propre devis")
        void prestataireRefuse() {
            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).accepter(demande(StatutDemande.OUVERTE), PRESTATAIRE, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Seul le client de la demande peut accepter ou refuser un devis");
        }

        @ParameterizedTest(name = "devis {0}")
        @EnumSource(value = StatutDevis.class, names = {"ACCEPTE", "REFUSE", "REMPLACE"})
        @DisplayName("un devis qui n'est plus en attente ne peut pas être accepté (un devis accepté n'est plus modifiable)")
        void devisNonPropose(StatutDevis statut) {
            assertThatThrownBy(() -> devis(statut).accepter(demande(StatutDemande.OUVERTE), CLIENT, MAINTENANT))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessage("Ce devis a déjà été " + statut.libelle() + " : il ne peut plus être accepté")
                .extracting(erreur -> ((ConflitDevisException) erreur).getCode()).isEqualTo(CodeRefus.DEVIS_CLOS);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"TERMINEE", "ANNULEE"})
        @DisplayName("un devis d'une demande terminée ou annulée ne peut plus être accepté")
        void demandeFermee(StatutDemande statutDemande) {
            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).accepter(demande(statutDemande), CLIENT, MAINTENANT))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessage("Cette demande est " + statutDemande.libelle() + " : elle n'accepte plus de devis")
                .extracting(erreur -> ((ConflitDevisException) erreur).getCode()).isEqualTo(CodeRefus.DEMANDE_CLOSE);
        }

        @Test
        @DisplayName("acceptable jusqu'à la dernière microseconde de validité, refusé dès l'échéance")
        void expiration() {
            Devis devis = devis(StatutDevis.PROPOSE);
            LocalDateTime echeance = devis.getExpireLe();

            assertThat(devis.accepter(demande(StatutDemande.OUVERTE), CLIENT, echeance.minusNanos(1_000)).getStatut())
                .isEqualTo(StatutDevis.ACCEPTE);
            assertThatThrownBy(() -> devis.accepter(demande(StatutDemande.OUVERTE), CLIENT, echeance))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessageContaining("expiré");
            assertThatThrownBy(() -> devis.accepter(demande(StatutDemande.OUVERTE), CLIENT, echeance.plusDays(3)))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessageContaining("expiré");
        }

        @Test
        @DisplayName("un tiers est refusé avant tout examen de l'état du devis")
        void accesControleEnPremier() {
            assertThatThrownBy(() -> devis(StatutDevis.ACCEPTE).accepter(demande(StatutDemande.ANNULEE), INTRUS, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class);
            assertThatThrownBy(() -> devis(StatutDevis.ACCEPTE).accepter(demande(StatutDemande.ANNULEE), PRESTATAIRE, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class);
        }

        @Test
        @DisplayName("la demande fournie doit être celle du devis (erreur de programmation sinon)")
        void autreDemande() {
            Demande autre = demande(StatutDemande.OUVERTE).toBuilder().id(UUID.randomUUID()).build();

            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).accepter(autre, CLIENT, MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("refuser(demande, userId, maintenant)")
    class Refuser {

        @Test
        @DisplayName("le client refuse : nouveau devis REFUSE daté, le reste est inchangé")
        void leClientRefuse() {
            Devis original = devis(StatutDevis.PROPOSE);

            Devis refuse = original.refuser(demande(StatutDemande.OUVERTE), CLIENT, MAINTENANT);

            assertThat(refuse.getStatut()).isEqualTo(StatutDevis.REFUSE);
            assertThat(refuse.getClotureLe()).isEqualTo(MAINTENANT);
            assertThat(refuse).usingRecursiveComparison().ignoringFields("statut", "clotureLe").isEqualTo(original);
            assertThat(original.getStatut()).isEqualTo(StatutDevis.PROPOSE);
        }

        @Test
        @DisplayName("un tiers est refusé comme si le devis n'existait pas ; le prestataire ne refuse pas à la place du client")
        void seulLeClient() {
            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).refuser(demande(StatutDemande.OUVERTE), INTRUS, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Devis inaccessible");
            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).refuser(demande(StatutDemande.OUVERTE), PRESTATAIRE, MAINTENANT))
                .isInstanceOf(AccesDevisRefuseException.class)
                .hasMessage("Seul le client de la demande peut accepter ou refuser un devis");
        }

        @ParameterizedTest(name = "devis {0}")
        @EnumSource(value = StatutDevis.class, names = {"ACCEPTE", "REFUSE", "REMPLACE"})
        @DisplayName("un devis qui n'est plus en attente ne peut pas être refusé (un devis accepté n'est plus modifiable)")
        void devisNonPropose(StatutDevis statut) {
            assertThatThrownBy(() -> devis(statut).refuser(demande(StatutDemande.OUVERTE), CLIENT, MAINTENANT))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessage("Ce devis a déjà été " + statut.libelle() + " : il ne peut plus être refusé")
                .extracting(erreur -> ((ConflitDevisException) erreur).getCode()).isEqualTo(CodeRefus.DEVIS_CLOS);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(StatutDemande.class)
        @DisplayName("refuser reste possible quel que soit l'état de la demande : clore un devis n'engage rien")
        void refusQuelleQueSoitLaDemande(StatutDemande statutDemande) {
            assertThat(devis(StatutDevis.PROPOSE).refuser(demande(statutDemande), CLIENT, MAINTENANT).getStatut())
                .isEqualTo(StatutDevis.REFUSE);
        }

        @Test
        @DisplayName("un devis expiré peut encore être refusé")
        void refusApresExpiration() {
            Devis devis = devis(StatutDevis.PROPOSE);

            assertThat(devis.refuser(demande(StatutDemande.OUVERTE), CLIENT, devis.getExpireLe().plusDays(1)).getStatut())
                .isEqualTo(StatutDevis.REFUSE);
        }

        @Test
        @DisplayName("la demande fournie doit être celle du devis (erreur de programmation sinon)")
        void autreDemande() {
            Demande autre = demande(StatutDemande.OUVERTE).toBuilder().id(UUID.randomUUID()).build();

            assertThatThrownBy(() -> devis(StatutDevis.PROPOSE).refuser(autre, CLIENT, MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("remplacer(maintenant)")
    class Remplacer {

        @Test
        @DisplayName("un devis en attente est remplacé : nouveau devis REMPLACE daté, le reste est inchangé")
        void remplaceUnDevisEnAttente() {
            Devis original = devis(StatutDevis.PROPOSE);

            Devis remplace = original.remplacer(MAINTENANT);

            assertThat(remplace.getStatut()).isEqualTo(StatutDevis.REMPLACE);
            assertThat(remplace.getClotureLe()).isEqualTo(MAINTENANT);
            assertThat(remplace).usingRecursiveComparison().ignoringFields("statut", "clotureLe").isEqualTo(original);
        }

        @Test
        @DisplayName("un devis accepté n'est plus modifiable : il ne peut pas être remplacé")
        void devisAccepte() {
            assertThatThrownBy(() -> devis(StatutDevis.ACCEPTE).remplacer(MAINTENANT))
                .isInstanceOf(ConflitDevisException.class)
                .hasMessageContaining("accepté");
        }

        @ParameterizedTest(name = "devis {0}")
        @EnumSource(value = StatutDevis.class, names = {"REFUSE", "REMPLACE"})
        @DisplayName("un devis déjà clos ne peut pas être remplacé")
        void devisClos(StatutDevis statut) {
            assertThatThrownBy(() -> devis(statut).remplacer(MAINTENANT))
                .isInstanceOf(ConflitDevisException.class);
        }
    }

    @Nested
    @DisplayName("estExpire(maintenant)")
    class EstExpire {

        @Test
        @DisplayName("un devis en attente expire à son échéance, pas avant")
        void devisEnAttente() {
            Devis devis = devis(StatutDevis.PROPOSE);

            assertThat(devis.estExpire(devis.getExpireLe().minusNanos(1_000))).isFalse();
            assertThat(devis.estExpire(devis.getExpireLe())).isTrue();
            assertThat(devis.estExpire(devis.getExpireLe().plusDays(1))).isTrue();
        }

        @ParameterizedTest(name = "devis {0}")
        @EnumSource(value = StatutDevis.class, names = {"ACCEPTE", "REFUSE", "REMPLACE"})
        @DisplayName("un devis clos n'expire plus : l'acceptation fige le montant")
        void devisClos(StatutDevis statut) {
            Devis devis = devis(statut);

            assertThat(devis.estExpire(devis.getExpireLe().plusDays(365))).isFalse();
        }
    }

    @ParameterizedTest(name = "{0} → « {1} »")
    @CsvSource(delimiter = '|', value = {
        "1        | 1 FCFA",
        "999      | 999 FCFA",
        "1000     | 1 000 FCFA",
        "25000    | 25 000 FCFA",
        "10000000 | 10 000 000 FCFA",
    })
    @DisplayName("libelleMontant() groupe les milliers par une espace simple")
    void libelleMontant(long montant, String attendu) {
        assertThat(devis(StatutDevis.PROPOSE).toBuilder().montantXof(montant).build().libelleMontant()).isEqualTo(attendu);
    }

    @Nested
    @DisplayName("toBuilder()")
    class ToBuilder {

        @Test
        @DisplayName("recopie chacun des champs du devis")
        void recopieTousLesChamps() throws IllegalAccessException {
            Devis original = devisComplet();

            Devis copie = original.toBuilder().build();

            assertThat(copie).isNotSameAs(original);
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(copie)).as("champ %s", champ.getName()).isEqualTo(champ.get(original));
            }
        }

        /** Garde : un champ laissé à sa valeur par défaut masquerait un oubli dans toBuilder(). */
        @Test
        @DisplayName("le jeu de test renseigne chaque champ de Devis avec une valeur différente du défaut")
        void leJeuDeTestRenseigneChaqueChamp() throws IllegalAccessException {
            Devis original = devisComplet();

            assertThat(champsDInstance()).isNotEmpty();
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(original))
                    .as("champ %s non renseigné dans le jeu de test", champ.getName())
                    .isNotNull()
                    .isNotEqualTo(Array.get(Array.newInstance(champ.getType(), 1), 0));
            }
        }

        private Devis devisComplet() {
            return devis(StatutDevis.ACCEPTE).toBuilder().clotureLe(MAINTENANT).build();
        }
    }

    private static List<Field> champsDInstance() {
        return Arrays.stream(Devis.class.getDeclaredFields())
            .filter(champ -> !Modifier.isStatic(champ.getModifiers()))
            .filter(champ -> !champ.isSynthetic())
            .peek(champ -> champ.setAccessible(true))
            .toList();
    }

    private static Devis devis(StatutDevis statut) {
        return Devis.builder()
            .id(DEVIS)
            .demandeId(DEMANDE)
            .prestataireId(PRESTATAIRE)
            .montantXof(25_000)
            .description("Remplacement du siphon")
            .statut(statut)
            .proposeLe(PROPOSE_LE)
            .expireLe(PROPOSE_LE.plusDays(30))
            .clotureLe(statut == StatutDevis.PROPOSE ? null : PROPOSE_LE.plusDays(2))
            .build();
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .clientNom("Awa Koné")
            .prestataireId(PRESTATAIRE)
            .prestataireNom("Yao Kouassi")
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .statut(statut)
            .createdAt(LocalDateTime.of(2026, 11, 30, 10, 0))
            .updatedAt(LocalDateTime.of(2026, 11, 30, 11, 0))
            .build();
    }
}

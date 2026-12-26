package com.kartier.domain.model.sequestre;

import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Sequestres;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.litige.SituationLitigieuse;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Séquestre des fonds d'une demande (#5) : ouverture sur le devis accepté, encaissement confirmé par le prestataire de
 * paiement, libération (confirmation du client ou délai de signalement écoulé), remboursement, décision d'un litige
 * (contrat de {@link SituationLitigieuse}, #9), transmission du règlement.
 */
class SequestreTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000004");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000005");
    private static final UUID DEVIS = UUID.fromString("dededede-0000-0000-0000-000000000006");
    private static final UUID SEQUESTRE = UUID.fromString("5e5e5e5e-0000-0000-0000-000000000007");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000008");
    /** Nanosecondes au-delà de la microseconde : les dates enregistrées doivent être tronquées. */
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);
    private static final LocalDateTime T_MICROS = T.withNano(123_456_000);
    private static final long MONTANT = Sequestres.MONTANT;

    @Nested
    @DisplayName("ouvrir")
    class Ouvrir {

        @Test
        @DisplayName("le devis accepté fixe le montant et les parties : PENDING, daté à la microseconde, rien d'autre")
        void surLeDevisAccepte() {
            Sequestre ouvert = Sequestre.ouvrir(demande(StatutDemande.EN_COURS), devis(StatutDevis.ACCEPTE, 37_500), T);

            assertThat(ouvert.getId()).isNull();
            assertThat(ouvert.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(ouvert.getDevisId()).isEqualTo(DEVIS);
            assertThat(ouvert.getClientId()).isEqualTo(CLIENT);
            assertThat(ouvert.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(ouvert.getMontantXof()).isEqualTo(37_500);
            assertThat(ouvert.getStatut()).isEqualTo(StatutSequestre.PENDING);
            assertThat(ouvert.getCreeLe()).isEqualTo(T_MICROS);
            assertThat(ouvert.getReferenceEncaissement()).isNull();
            assertThat(ouvert.getEncaisseLe()).isNull();
            assertThat(ouvert.getMotifCloture()).isNull();
            assertThat(ouvert.getClosLe()).isNull();
            assertThat(ouvert.getRepartition()).isEmpty();
            assertThat(ouvert.getLitigeId()).isNull();
            assertThat(ouvert.getReglement()).isNull();
            assertThat(ouvert.getReferenceReglement()).isNull();
            assertThat(ouvert.getReglementTransmisLe()).isNull();
        }

        @ParameterizedTest(name = "devis {0}")
        @EnumSource(value = StatutDevis.class, names = {"PROPOSE", "REFUSE", "REMPLACE"})
        @DisplayName("seul un devis accepté ouvre un séquestre : son montant est le seul qui fasse foi")
        void devisNonAccepte(StatutDevis statut) {
            assertThatThrownBy(() -> Sequestre.ouvrir(demande(StatutDemande.EN_COURS), devis(statut, MONTANT), T))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("le devis doit être celui de la demande, émis par son prestataire")
        void devisDUneAutreDemandeOuDUnAutrePrestataire() {
            Devis ailleurs = devis(StatutDevis.ACCEPTE, MONTANT).toBuilder().demandeId(UUID.randomUUID()).build();
            Devis dUnAutre = devis(StatutDevis.ACCEPTE, MONTANT).toBuilder().prestataireId(INTRUS).build();

            assertThatThrownBy(() -> Sequestre.ouvrir(demande(StatutDemande.EN_COURS), ailleurs, T))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Sequestre.ouvrir(demande(StatutDemande.EN_COURS), dUnAutre, T))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("encaisser (confirmation du prestataire de paiement, #4)")
    class Encaisser {

        @Test
        @DisplayName("PENDING → HELD : référence et date d'encaissement enregistrées, rien d'autre ne change")
        void paiementRecu() {
            Sequestre detenu = enAttente().encaisser("FLW-123", MONTANT, T).orElseThrow();

            assertThat(detenu.getStatut()).isEqualTo(StatutSequestre.HELD);
            assertThat(detenu.getReferenceEncaissement()).isEqualTo("FLW-123");
            assertThat(detenu.getEncaisseLe()).isEqualTo(T_MICROS);
            assertThat(detenu).usingRecursiveComparison()
                .ignoringFields("statut", "referenceEncaissement", "encaisseLe")
                .isEqualTo(enAttente());
        }

        @ParameterizedTest(name = "{0} FCFA reçus")
        @ValueSource(longs = {24_999, 25_001, 1, 0, -25_000})
        @DisplayName("un montant reçu différent du devis accepté n'est pas enregistré")
        void montantNonConforme(long recu) {
            assertConflit(() -> enAttente().encaisser("FLW-123", recu, T), Motif.MONTANT_NON_CONFORME);
        }

        @Test
        @DisplayName("la même confirmation reçue deux fois (webhook rejoué) ne change rien, même après règlement")
        void confirmationRejouee() {
            Sequestre detenu = detenu();
            Sequestre regle = libere(detenu);

            assertThat(detenu.encaisser(Sequestres.REFERENCE_ENCAISSEMENT, MONTANT, T.plusDays(1))).isEmpty();
            assertThat(regle.encaisser(Sequestres.REFERENCE_ENCAISSEMENT, MONTANT, T.plusDays(1))).isEmpty();
        }

        @ParameterizedTest(name = "séquestre {0}")
        @EnumSource(value = StatutSequestre.class, names = {"HELD", "RELEASED", "REFUNDED", "SPLIT"})
        @DisplayName("un second paiement, d'une autre référence, est signalé et jamais confondu avec le premier")
        void secondPaiement(StatutSequestre statut) {
            Sequestre deja = statut == StatutSequestre.HELD ? detenu() : regle(detenu(), repartition(statut));

            assertConflit(() -> deja.encaisser("FLW-AUTRE", MONTANT, T.plusDays(1)), Motif.ENCAISSEMENT_EN_DOUBLE);
        }

        @Test
        @DisplayName("paiement arrivé après l'annulation de la demande : reçu, et aussitôt à rembourser en entier")
        void apresAnnulation() {
            Sequestre annule = Sequestres.annule(enAttente(), T.minusHours(1));

            Sequestre rembourse = annule.encaisser("FLW-123", MONTANT, T).orElseThrow();

            assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
            assertThat(rembourse.getReferenceEncaissement()).isEqualTo("FLW-123");
            assertThat(rembourse.getEncaisseLe()).isEqualTo(T_MICROS);
            assertThat(rembourse.getRepartition()).contains(new Repartition(0, MONTANT));
            assertThat(rembourse.getMotifCloture()).isEqualTo(MotifCloture.DEMANDE_ANNULEE);
            assertThat(rembourse.getClosLe()).isEqualTo(T_MICROS);
            assertThat(rembourse.getReglement()).isEqualTo(StatutReglement.A_TRANSMETTRE);
            assertThat(rembourse.getLitigeId()).isNull();
        }

        @Test
        @DisplayName("la référence du prestataire de paiement : obligatoire, 100 caractères au plus, sans caractère de contrôle")
        void reference() {
            assertThatCode(() -> enAttente().encaisser("r".repeat(100), MONTANT, T)).doesNotThrowAnyException();
            for (String invalide : Arrays.asList(null, "", "   ", "r".repeat(101), "FLW\u0000123", "FLW\n123")) {
                assertThatThrownBy(() -> enAttente().encaisser(invalide, MONTANT, T))
                    .as("référence %s", invalide)
                    .isInstanceOf(IllegalArgumentException.class);
            }
        }
    }

    @Nested
    @DisplayName("regulariser (tâche planifiée)")
    class Regulariser {

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "TERMINEE"})
        @DisplayName("PENDING : rien à faire tant que la demande n'est pas annulée (le paiement reste attendu)")
        void enAttenteRienAFaire(StatutDemande statut) {
            Demande demande = demande(statut, T.minusDays(30));

            assertThat(enAttente().regulariser(demande, sansLitige(demande), T)).isEmpty();
        }

        @Test
        @DisplayName("PENDING sur une demande annulée → CANCELLED : plus aucun paiement attendu, aucun fonds à régler")
        void enAttenteDemandeAnnulee() {
            Demande annulee = demande(StatutDemande.ANNULEE, T.minusHours(2));

            Sequestre annule = enAttente().regulariser(annulee, sansLitige(annulee), T).orElseThrow();

            assertThat(annule.getStatut()).isEqualTo(StatutSequestre.CANCELLED);
            assertThat(annule.getMotifCloture()).isEqualTo(MotifCloture.DEMANDE_ANNULEE);
            assertThat(annule.getClosLe()).isEqualTo(T_MICROS);
            assertThat(annule.getRepartition()).isEmpty();
            assertThat(annule.getReglement()).isNull();
            assertThat(annule.getEncaisseLe()).isNull();
        }

        @ParameterizedTest(name = "litige {0}")
        @EnumSource(value = com.kartier.domain.model.litige.StatutLitige.class, names = {"OPEN", "MEDIATION", "ARBITRATION"})
        @DisplayName("un litige en cours bloque tout : ni libération (délai écoulé) ni remboursement")
        void litigeEnCours(com.kartier.domain.model.litige.StatutLitige statut) {
            Demande termineeDepuisLongtemps = demande(StatutDemande.TERMINEE, T.minusDays(30));
            Demande annulee = demande(StatutDemande.ANNULEE, T.minusDays(30));

            assertThat(detenu().regulariser(termineeDepuisLongtemps, avecLitige(termineeDepuisLongtemps, litige(statut)), T)).isEmpty();
            assertThat(detenu().regulariser(annulee, avecLitige(annulee, litige(statut)), T)).isEmpty();
        }

        @Test
        @DisplayName("décision en faveur du client : remboursement intégral, même demande en cours et avant tout délai")
        void decisionClient() {
            Demande enCours = demande(StatutDemande.EN_COURS, T.minusDays(1));

            Sequestre rembourse = detenu().regulariser(enCours, tranche(enCours, BeneficiaireDecision.CLIENT, 0), T).orElseThrow();

            assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
            assertThat(rembourse.getRepartition()).contains(new Repartition(0, MONTANT));
            assertThat(rembourse.getMotifCloture()).isEqualTo(MotifCloture.DECISION_LITIGE);
            assertThat(rembourse.getLitigeId()).isEqualTo(LITIGE);
            assertThat(rembourse.getClosLe()).isEqualTo(T_MICROS);
            assertThat(rembourse.getReglement()).isEqualTo(StatutReglement.A_TRANSMETTRE);
        }

        @Test
        @DisplayName("décision en faveur du prestataire : libération intégrale par la décision, sans attendre le délai")
        void decisionPrestataire() {
            Demande termineeHier = demande(StatutDemande.TERMINEE, T.minusDays(1));

            Sequestre libere = detenu().regulariser(termineeHier, tranche(termineeHier, BeneficiaireDecision.PRESTATAIRE, 100), T)
                .orElseThrow();

            assertThat(libere.getStatut()).isEqualTo(StatutSequestre.RELEASED);
            assertThat(libere.getRepartition()).contains(new Repartition(MONTANT, 0));
            assertThat(libere.getMotifCloture()).isEqualTo(MotifCloture.DECISION_LITIGE);
            assertThat(libere.getLitigeId()).isEqualTo(LITIGE);
        }

        @Test
        @DisplayName("décision partagée : la répartition de la décision, au franc près (arrondi au profit du client)")
        void decisionPartagee() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));
            Sequestre detenu = detenu().toBuilder().montantXof(25_001).build();

            Sequestre reparti = detenu.regulariser(terminee, tranche(terminee, BeneficiaireDecision.PARTAGE, 40), T).orElseThrow();

            assertThat(reparti.getStatut()).isEqualTo(StatutSequestre.SPLIT);
            assertThat(reparti.getRepartition()).contains(new Repartition(10_000, 15_001));
            assertThat(reparti.getMotifCloture()).isEqualTo(MotifCloture.DECISION_LITIGE);
        }

        @Test
        @DisplayName("une part du prestataire arrondie à zéro franc est un remboursement : le statut dit ce qui est réellement versé")
        void partageArrondiAZero() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));
            Sequestre detenu = detenu().toBuilder().montantXof(50).build();

            Sequestre rembourse = detenu.regulariser(terminee, tranche(terminee, BeneficiaireDecision.PARTAGE, 1), T).orElseThrow();

            assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
            assertThat(rembourse.getRepartition()).contains(new Repartition(0, 50));
        }

        @Test
        @DisplayName("fonds détenus sur une demande annulée, sans litige : remboursement intégral au client")
        void demandeAnnulee() {
            Demande annulee = demande(StatutDemande.ANNULEE, T.minusMinutes(5));

            Sequestre rembourse = detenu().regulariser(annulee, sansLitige(annulee), T).orElseThrow();

            assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
            assertThat(rembourse.getRepartition()).contains(new Repartition(0, MONTANT));
            assertThat(rembourse.getMotifCloture()).isEqualTo(MotifCloture.DEMANDE_ANNULEE);
            assertThat(rembourse.getLitigeId()).isNull();
        }

        @Test
        @DisplayName("demande terminée : libération automatique à la fin du délai de signalement (7 jours), pas une microseconde avant")
        void liberationAutomatique() {
            LocalDateTime termineeLe = T.minusDays(10);
            Demande terminee = demande(StatutDemande.TERMINEE, termineeLe);
            LocalDateTime fin = termineeLe.plus(Litige.DELAI_DE_SIGNALEMENT);

            assertThat(Litige.DELAI_DE_SIGNALEMENT).isEqualTo(Duration.ofDays(7));
            assertThat(detenu().regulariser(terminee, sansLitige(terminee), fin.minusNanos(1_000))).isEmpty();
            Sequestre libere = detenu().regulariser(terminee, sansLitige(terminee), fin).orElseThrow();
            assertThat(detenu().regulariser(terminee, sansLitige(terminee), fin.plusDays(3))).isPresent();

            assertThat(libere.getStatut()).isEqualTo(StatutSequestre.RELEASED);
            assertThat(libere.getRepartition()).contains(new Repartition(MONTANT, 0));
            assertThat(libere.getMotifCloture()).isEqualTo(MotifCloture.LIBERATION_AUTOMATIQUE);
            assertThat(libere.getClosLe()).isEqualTo(fin.withNano(123_456_000));
            assertThat(libere.getReglement()).isEqualTo(StatutReglement.A_TRANSMETTRE);
            assertThat(libere.getLitigeId()).isNull();
        }

        @Test
        @DisplayName("un litige retiré ne pèse plus rien : la libération automatique a lieu")
        void litigeRetire() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(8));
            Litige retire = Litiges.retire(Litiges.ouvert(LITIGE, terminee, CLIENT, T.minusDays(7)), T.minusDays(6));

            assertThat(detenu().regulariser(terminee, avecLitige(terminee, retire), T)).get()
                .extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.RELEASED);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS"})
        @DisplayName("fonds détenus, prestation non terminée et sans litige : on attend")
        void prestationEnCours(StatutDemande statut) {
            Demande demande = demande(statut, T.minusDays(30));

            assertThat(detenu().regulariser(demande, sansLitige(demande), T)).isEmpty();
        }

        @Test
        @DisplayName("un séquestre annulé ou déjà réglé n'est plus jamais modifié")
        void definitif() {
            Demande annulee = demande(StatutDemande.ANNULEE, T.minusDays(30));
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(30));

            assertThat(Sequestres.annule(enAttente(), T.minusDays(1)).regulariser(annulee, sansLitige(annulee), T)).isEmpty();
            for (StatutSequestre regle : List.of(StatutSequestre.RELEASED, StatutSequestre.REFUNDED, StatutSequestre.SPLIT)) {
                Sequestre clos = regle(detenu(), repartition(regle));
                assertThat(clos.regulariser(terminee, sansLitige(terminee), T)).as("%s", regle).isEmpty();
                assertThat(clos.regulariser(terminee, tranche(terminee, BeneficiaireDecision.CLIENT, 0), T)).as("%s", regle).isEmpty();
            }
        }

        @Test
        @DisplayName("la demande et la situation doivent être celles du séquestre")
        void autreDemande() {
            Demande autre = Litiges.demande(UUID.randomUUID(), CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, T.minusDays(30));
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(30));

            assertThatThrownBy(() -> detenu().regulariser(autre, sansLitige(autre), T))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> detenu().regulariser(terminee, sansLitige(autre), T))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("libererSurConfirmation (le client confirme la prestation)")
    class LibererSurConfirmation {

        @Test
        @DisplayName("le client d'une prestation terminée libère les fonds sans attendre le délai de signalement")
        void leClientLibere() {
            Demande termineeALInstant = demande(StatutDemande.TERMINEE, T.minusMinutes(1));

            Sequestre libere = detenu().libererSurConfirmation(termineeALInstant, CLIENT, sansLitige(termineeALInstant), T);

            assertThat(libere.getStatut()).isEqualTo(StatutSequestre.RELEASED);
            assertThat(libere.getRepartition()).contains(new Repartition(MONTANT, 0));
            assertThat(libere.getMotifCloture()).isEqualTo(MotifCloture.CONFIRMATION_CLIENT);
            assertThat(libere.getClosLe()).isEqualTo(T_MICROS);
            assertThat(libere.getReglement()).isEqualTo(StatutReglement.A_TRANSMETTRE);
            assertThat(libere.getLitigeId()).isNull();
        }

        @Test
        @DisplayName("un tiers est refusé sans rien apprendre, avant tout examen de l'état ; le prestataire n'est pas le payeur")
        void acces() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));

            for (UUID etranger : Arrays.asList(INTRUS, null)) {
                assertThatThrownBy(() -> enAttente().libererSurConfirmation(terminee, etranger, sansLitige(terminee), T))
                    .isInstanceOf(AccesSequestreRefuseException.class)
                    .hasMessage("Demande inaccessible");
            }
            assertThatThrownBy(() -> detenu().libererSurConfirmation(terminee, PRESTATAIRE, sansLitige(terminee), T))
                .isInstanceOf(AccesSequestreRefuseException.class)
                .hasMessage("Seul le client de la demande peut libérer les fonds");
        }

        @Test
        @DisplayName("aucun paiement reçu (en attente ou annulé) : rien à libérer")
        void aucunPaiement() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));

            assertConflit(() -> enAttente().libererSurConfirmation(terminee, CLIENT, sansLitige(terminee), T),
                Motif.PAIEMENT_NON_RECU);
            assertConflit(() -> Sequestres.annule(enAttente(), T).libererSurConfirmation(terminee, CLIENT, sansLitige(terminee), T),
                Motif.PAIEMENT_NON_RECU);
        }

        @ParameterizedTest(name = "séquestre {0}")
        @EnumSource(value = StatutSequestre.class, names = {"RELEASED", "REFUNDED", "SPLIT"})
        @DisplayName("des fonds déjà réglés ne se libèrent pas deux fois")
        void dejaRegle(StatutSequestre statut) {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));

            assertConflit(() -> regle(detenu(), repartition(statut)).libererSurConfirmation(terminee, CLIENT, sansLitige(terminee), T),
                Motif.DEJA_REGLE);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "ANNULEE"})
        @DisplayName("tant que le prestataire n'a pas terminé la prestation, rien n'est libéré")
        void prestationNonTerminee(StatutDemande statut) {
            Demande demande = demande(statut, T.minusDays(1));

            assertConflit(() -> detenu().libererSurConfirmation(demande, CLIENT, sansLitige(demande), T),
                Motif.PRESTATION_NON_TERMINEE);
        }

        @Test
        @DisplayName("un litige en cours bloque la libération ; un litige tranché impose sa décision, pas la confirmation")
        void litiges() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));

            assertConflit(() -> detenu().libererSurConfirmation(terminee, CLIENT,
                avecLitige(terminee, litige(com.kartier.domain.model.litige.StatutLitige.MEDIATION)), T), Motif.LITIGE_EN_COURS);
            assertConflit(() -> detenu().libererSurConfirmation(terminee, CLIENT,
                tranche(terminee, BeneficiaireDecision.CLIENT, 0), T), Motif.DECISION_A_APPLIQUER);
        }

        @Test
        @DisplayName("participant : son rôle dans la demande ; inconnu ou absent : refus sans détail")
        void exigerParticipant() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(1));

            assertThat(Sequestre.exigerParticipant(terminee, CLIENT)).isEqualTo(ParticipantDemande.CLIENT);
            assertThat(Sequestre.exigerParticipant(terminee, PRESTATAIRE)).isEqualTo(ParticipantDemande.PRESTATAIRE);
            assertThatThrownBy(() -> Sequestre.exigerParticipant(terminee, INTRUS))
                .isInstanceOf(AccesSequestreRefuseException.class)
                .hasMessage("Demande inaccessible");
        }
    }

    @Nested
    @DisplayName("règlement")
    class Reglement {

        @Test
        @DisplayName("ordre de règlement d'un séquestre réglé : parts, parties, encaissement d'origine, référence d'idempotence")
        void ordre() {
            Sequestre reparti = regle(detenu(), new Repartition(10_000, 15_000));

            OrdreReglement ordre = reparti.ordreDeReglement();

            assertThat(ordre).isEqualTo(new OrdreReglement(SEQUESTRE, DEMANDE, PRESTATAIRE, 10_000, CLIENT, 15_000,
                Sequestres.REFERENCE_ENCAISSEMENT));
        }

        @Test
        @DisplayName("ordre transmis : référence et date enregistrées, rien d'autre ne change")
        void transmis() {
            Sequestre regle = libere(detenu());

            Sequestre transmis = regle.reglementTransmis("FLW-REG-9", T);

            assertThat(transmis.getReglement()).isEqualTo(StatutReglement.TRANSMIS);
            assertThat(transmis.getReferenceReglement()).isEqualTo("FLW-REG-9");
            assertThat(transmis.getReglementTransmisLe()).isEqualTo(T_MICROS);
            assertThat(transmis).usingRecursiveComparison()
                .ignoringFields("reglement", "referenceReglement", "reglementTransmisLe")
                .isEqualTo(regle);
        }

        @Test
        @DisplayName("aucun ordre ni transmission sans fonds réglés, ni deux transmissions du même ordre")
        void horsReglement() {
            Sequestre transmis = Sequestres.transmis(libere(detenu()), T);

            for (Sequestre sansOrdre : List.of(enAttente(), detenu(), Sequestres.annule(enAttente(), T))) {
                assertThatThrownBy(sansOrdre::ordreDeReglement).isInstanceOf(IllegalStateException.class);
                assertThatThrownBy(() -> sansOrdre.reglementTransmis("FLW-REG-9", T)).isInstanceOf(IllegalStateException.class);
            }
            assertThatThrownBy(() -> transmis.reglementTransmis("FLW-REG-9", T)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> libere(detenu()).reglementTransmis(" ", T)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("libération automatique prévue")
    class LiberationAutomatiquePrevue {

        @Test
        @DisplayName("fonds détenus, prestation terminée, aucun litige : à la fin du délai de signalement")
        void prevue() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(2));

            assertThat(detenu().liberationAutomatiqueLe(terminee, sansLitige(terminee)))
                .contains(T.minusDays(2).plus(Litige.DELAI_DE_SIGNALEMENT));
            assertThat(Sequestre.clotureAuPlusTardPourLiberation(T)).isEqualTo(T.minus(Litige.DELAI_DE_SIGNALEMENT));
        }

        @Test
        @DisplayName("aucune date si rien ne sera libéré automatiquement : paiement attendu, prestation en cours, litige, déjà réglé")
        void nonPrevue() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(2));
            Demande enCours = demande(StatutDemande.EN_COURS, T.minusDays(2));

            assertThat(enAttente().liberationAutomatiqueLe(terminee, sansLitige(terminee))).isEmpty();
            assertThat(detenu().liberationAutomatiqueLe(enCours, sansLitige(enCours))).isEmpty();
            assertThat(detenu().liberationAutomatiqueLe(terminee,
                avecLitige(terminee, litige(com.kartier.domain.model.litige.StatutLitige.OPEN)))).isEmpty();
            assertThat(detenu().liberationAutomatiqueLe(terminee, tranche(terminee, BeneficiaireDecision.PRESTATAIRE, 100))).isEmpty();
            assertThat(libere(detenu()).liberationAutomatiqueLe(terminee, sansLitige(terminee))).isEmpty();
        }

        @Test
        @DisplayName("l'état lu par les parties porte la situation des litiges et la date prévue")
        void etat() {
            Demande terminee = demande(StatutDemande.TERMINEE, T.minusDays(2));
            Demande bloquee = demande(StatutDemande.TERMINEE, T.minusDays(2));

            EtatSequestre libre = EtatSequestre.de(detenu(), terminee, sansLitige(terminee));
            EtatSequestre enLitige = EtatSequestre.de(detenu(), bloquee,
                avecLitige(bloquee, litige(com.kartier.domain.model.litige.StatutLitige.ARBITRATION)));

            assertThat(libre).usingRecursiveComparison().isEqualTo(new EtatSequestre(detenu(), EtatFondsLitige.LIBRE,
                T.minusDays(2).plus(Litige.DELAI_DE_SIGNALEMENT)));
            assertThat(enLitige).usingRecursiveComparison().isEqualTo(new EtatSequestre(detenu(), EtatFondsLitige.BLOQUE, null));
            assertThat(enLitige.liberationAutomatiqueLe()).isNull();
        }
    }

    @Nested
    @DisplayName("toBuilder()")
    class ToBuilder {

        @Test
        @DisplayName("recopie chacun des champs du séquestre")
        void recopieTousLesChamps() throws IllegalAccessException {
            Sequestre original = complet();

            Sequestre copie = original.toBuilder().build();

            assertThat(copie).isNotSameAs(original);
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(copie)).as("champ %s", champ.getName()).isEqualTo(champ.get(original));
            }
        }

        /** Garde : un champ laissé à sa valeur par défaut masquerait un oubli dans toBuilder(). */
        @Test
        @DisplayName("le jeu de test renseigne chaque champ de Sequestre avec une valeur différente du défaut")
        void leJeuDeTestRenseigneChaqueChamp() throws IllegalAccessException {
            Sequestre original = complet();

            assertThat(champsDInstance()).hasSize(17);
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(original))
                    .as("champ %s non renseigné dans le jeu de test", champ.getName())
                    .isNotNull()
                    .isNotEqualTo(Array.get(Array.newInstance(champ.getType(), 1), 0));
            }
        }

        private Sequestre complet() {
            return Sequestres.transmis(regle(detenu(), new Repartition(10_000, 15_000)).toBuilder().litigeId(LITIGE).build(),
                T.plusDays(2));
        }

        private List<Field> champsDInstance() {
            return Arrays.stream(Sequestre.class.getDeclaredFields())
                .filter(champ -> !Modifier.isStatic(champ.getModifiers()))
                .peek(champ -> champ.setAccessible(true))
                .toList();
        }
    }

    // --- Données -----------------------------------------------------------------------------------------------

    private static Demande demande(StatutDemande statut) {
        return demande(statut, T.minusDays(1));
    }

    private static Demande demande(StatutDemande statut, LocalDateTime majLe) {
        return Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, statut, majLe);
    }

    private static Devis devis(StatutDevis statut, long montant) {
        return Devis.builder()
            .id(DEVIS)
            .demandeId(DEMANDE)
            .prestataireId(PRESTATAIRE)
            .montantXof(montant)
            .description("Remplacement du chauffe-eau")
            .statut(statut)
            .proposeLe(T.minusDays(3))
            .expireLe(T.plusDays(27))
            .clotureLe(statut == StatutDevis.PROPOSE ? null : T.minusDays(2))
            .build();
    }

    private static Sequestre enAttente() {
        return Sequestres.enAttente(SEQUESTRE, demande(StatutDemande.EN_COURS), DEVIS, T.minusDays(5));
    }

    private static Sequestre detenu() {
        return Sequestres.detenu(enAttente(), T.minusDays(4));
    }

    private static Sequestre libere(Sequestre detenu) {
        return regle(detenu, new Repartition(MONTANT, 0));
    }

    private static Sequestre regle(Sequestre detenu, Repartition repartition) {
        return Sequestres.regle(detenu, repartition, MotifCloture.LIBERATION_AUTOMATIQUE, null, T.minusDays(1));
    }

    private static Repartition repartition(StatutSequestre regle) {
        return switch (regle) {
            case RELEASED -> new Repartition(MONTANT, 0);
            case REFUNDED -> new Repartition(0, MONTANT);
            case SPLIT -> new Repartition(10_000, 15_000);
            case PENDING, HELD, CANCELLED -> throw new IllegalArgumentException(regle + " n'est pas un règlement");
        };
    }

    private static Litige litige(com.kartier.domain.model.litige.StatutLitige statut) {
        Demande demande = demande(StatutDemande.TERMINEE, T.minusDays(30));
        Litige ouvert = Litiges.ouvert(LITIGE, demande, CLIENT, T.minusDays(25));
        return switch (statut) {
            case OPEN -> ouvert;
            case MEDIATION -> Litiges.enMediation(ouvert, T.minusDays(24));
            case ARBITRATION -> Litiges.enArbitrage(Litiges.enMediation(ouvert, T.minusDays(24)), T.minusDays(20));
            case RESOLVED, CLOSED -> throw new IllegalArgumentException(statut + " n'est pas en cours");
        };
    }

    private static SituationLitigieuse sansLitige(Demande demande) {
        return SituationLitigieuse.de(demande, List.of());
    }

    private static SituationLitigieuse avecLitige(Demande demande, Litige litige) {
        return SituationLitigieuse.de(demande, List.of(litige));
    }

    private static SituationLitigieuse tranche(Demande demande, BeneficiaireDecision enFaveurDe, int partPrestataire) {
        Litige enMediation = Litiges.enMediation(Litiges.ouvert(LITIGE, demande, CLIENT, T.minusDays(3)), T.minusDays(2));
        return avecLitige(demande, Litiges.tranche(enMediation, enFaveurDe, partPrestataire, ADMIN, T.minusHours(1)));
    }

    private static void assertConflit(ThrowingCallable appel, Motif motif) {
        assertThatThrownBy(appel)
            .isInstanceOf(ConflitSequestreException.class)
            .satisfies(conflit -> exigerMessagePresentable(conflit.getMessage()))
            .extracting("motif").isEqualTo(motif);
    }

    /**
     * Tout conflit a un message présentable (#28) : aucun nom technique de statut (« RESOLVED », « EN_COURS »…), que
     * l'utilisateur lirait tel quel.
     */
    private static void exigerMessagePresentable(String message) {
        java.util.stream.Stream.of(com.kartier.domain.model.litige.StatutLitige.values(), com.kartier.domain.model.StatutDemande.values(),
                com.kartier.domain.model.sequestre.StatutSequestre.values())
            .flatMap(java.util.Arrays::stream)
            .forEach(statut -> assertThat(message).as("message « %s »", message)
                .doesNotContainPattern("\\b" + statut.name() + "\\b"));
    }
}

package com.kartier.domain.model.litige;

import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitLitigeException.Motif;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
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

import static com.kartier.domain.model.litige.ActeurLitige.ADMINISTRATEUR;
import static com.kartier.domain.model.litige.ActeurLitige.AUTEUR;
import static com.kartier.domain.model.litige.ActeurLitige.DEFENDEUR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Litige sur une demande (#9) : ouverture par un participant, escalade signalement → médiation → arbitrage, retrait
 * par l'auteur, décision d'un administrateur. Toutes les dates viennent de l'appelant ({@code maintenant}).
 */
class LitigeTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000004");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000005");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000006");

    /** Instant de référence, avec des nanosecondes : PostgreSQL n'en garde que les microsecondes. */
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);
    private static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention de lundi.";
    private static final String MOTIVATION = "Les photos montrent une fuite persistante : intervention non conforme.";

    @Nested
    @DisplayName("ouvrir")
    class Ouvrir {

        @Test
        @DisplayName("le client ouvre un litige sur une demande en cours : OPEN, horodaté, sans étape ni décision")
        void parLeClient() {
            Litige litige = Litige.ouvrir(enCours(), List.of(), CLIENT, MotifLitige.PRESTATION_NON_CONFORME,
                "  " + DESCRIPTION + "\n", T);

            assertThat(litige.getId()).isNull();
            assertThat(litige.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(litige.getAuteurId()).isEqualTo(CLIENT);
            assertThat(litige.getRoleAuteur()).isEqualTo(ParticipantDemande.CLIENT);
            assertThat(litige.getMotif()).isEqualTo(MotifLitige.PRESTATION_NON_CONFORME);
            assertThat(litige.getDescription()).isEqualTo(DESCRIPTION);
            assertThat(litige.getStatut()).isEqualTo(StatutLitige.OPEN);
            assertThat(litige.getOuvertLe()).isEqualTo(T.withNano(123_456_000));
            assertThat(litige.getMediationLe()).isNull();
            assertThat(litige.getMediationDemandeePar()).isNull();
            assertThat(litige.getArbitrageLe()).isNull();
            assertThat(litige.getArbitrageDemandePar()).isNull();
            assertThat(litige.getClosLe()).isNull();
            assertThat(litige.getDecision()).isEmpty();
        }

        @Test
        @DisplayName("le prestataire ouvre un litige sur une demande terminée : son rôle est enregistré")
        void parLePrestataire() {
            Litige litige = Litige.ouvrir(terminee(T.minusDays(1)), List.of(), PRESTATAIRE, MotifLitige.NON_PAIEMENT,
                DESCRIPTION, T);

            assertThat(litige.getAuteurId()).isEqualTo(PRESTATAIRE);
            assertThat(litige.getRoleAuteur()).isEqualTo(ParticipantDemande.PRESTATAIRE);
        }

        @Test
        @DisplayName("un tiers est refusé avant tout autre contrôle (403), même sur une demande non acceptée")
        void tiers() {
            assertThatThrownBy(() -> Litige.ouvrir(demande(StatutDemande.OUVERTE, T), List.of(), TIERS,
                MotifLitige.AUTRE, "", T))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessage("Demande inaccessible");
            assertThatThrownBy(() -> Litige.ouvrir(enCours(), List.of(), null, MotifLitige.AUTRE, DESCRIPTION, T))
                .isInstanceOf(AccesLitigeRefuseException.class);
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "ANNULEE"})
        @DisplayName("seule une demande acceptée (en cours ou terminée) peut faire l'objet d'un litige (409)")
        void demandeNonAcceptee(StatutDemande statut) {
            assertConflit(() -> Litige.ouvrir(demande(statut, T), List.of(), CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.DEMANDE_NON_ACCEPTEE);
        }

        @Test
        @DisplayName("demande terminée : signalement possible jusqu'à 7 jours après la clôture, exclus")
        void delaiDeSignalement() {
            assertThat(Litige.DELAI_DE_SIGNALEMENT).isEqualTo(Duration.ofDays(7));
            LocalDateTime clotureJusteDansLeDelai = T.minusDays(7).plusNanos(1_000);

            assertThat(Litige.ouvrir(terminee(clotureJusteDansLeDelai), List.of(), CLIENT, MotifLitige.AUTRE,
                DESCRIPTION, T).getStatut()).isEqualTo(StatutLitige.OPEN);
            assertConflit(() -> Litige.ouvrir(terminee(T.minusDays(7)), List.of(), CLIENT, MotifLitige.AUTRE,
                DESCRIPTION, T), Motif.DELAI_DE_SIGNALEMENT_DEPASSE);
        }

        @Test
        @DisplayName("demande en cours : aucun délai, même acceptée il y a longtemps")
        void enCoursSansDelai() {
            Demande ancienne = demande(StatutDemande.EN_COURS, T.minusDays(90));

            assertThat(Litige.ouvrir(ancienne, List.of(), CLIENT, MotifLitige.RETARD_OU_ABSENCE, DESCRIPTION, T)
                .getStatut()).isEqualTo(StatutLitige.OPEN);
        }

        @Test
        @DisplayName("sans autre partie (prestataire disparu, ou client prestataire de sa propre demande) : 409")
        void sansAutrePartie() {
            Demande sansPrestataire = enCours().toBuilder().prestataireId(null).build();
            Demande aSoiMeme = enCours().toBuilder().prestataireId(CLIENT).build();

            assertConflit(() -> Litige.ouvrir(sansPrestataire, List.of(), CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.AUCUNE_AUTRE_PARTIE);
            assertConflit(() -> Litige.ouvrir(aSoiMeme, List.of(), CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.AUCUNE_AUTRE_PARTIE);
        }

        @ParameterizedTest(name = "litige {0} de l'autre partie")
        @EnumSource(value = StatutLitige.class, names = {"OPEN", "MEDIATION", "ARBITRATION"})
        @DisplayName("au plus un litige en cours par demande, qu'il vienne de l'une ou l'autre partie")
        void unSeulLitigeEnCours(StatutLitige statut) {
            List<Litige> existants = List.of(litige(statut, PRESTATAIRE));

            assertConflit(() -> Litige.ouvrir(enCours(), existants, CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.LITIGE_EN_COURS);
        }

        @Test
        @DisplayName("un litige tranché est définitif : plus aucun litige sur la demande")
        void dejaTranche() {
            List<Litige> existants = List.of(litige(StatutLitige.RESOLVED, PRESTATAIRE));

            assertConflit(() -> Litige.ouvrir(enCours(), existants, CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.LITIGE_DEJA_TRANCHE);
        }

        @Test
        @DisplayName("le retrait est définitif pour son auteur ; l'autre partie peut encore ouvrir le sien")
        void retraitDefinitifPourSonAuteur() {
            List<Litige> existants = List.of(litige(StatutLitige.CLOSED, CLIENT));

            assertConflit(() -> Litige.ouvrir(enCours(), existants, CLIENT, MotifLitige.AUTRE, DESCRIPTION, T),
                Motif.DESISTEMENT_DEFINITIF);
            assertThat(Litige.ouvrir(enCours(), existants, PRESTATAIRE, MotifLitige.AUTRE, DESCRIPTION, T).getStatut())
                .isEqualTo(StatutLitige.OPEN);
        }

        @Test
        @DisplayName("les litiges fournis doivent être ceux de la demande")
        void litigesDUneAutreDemande() {
            Litige ailleurs = litige(StatutLitige.CLOSED, CLIENT).toBuilder().demandeId(UUID.randomUUID()).build();

            assertThatThrownBy(() -> Litige.ouvrir(enCours(), List.of(ailleurs), PRESTATAIRE, MotifLitige.AUTRE,
                DESCRIPTION, T)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("motif obligatoire, et propre à la partie qui l'invoque (400)")
        void motif() {
            assertInvalide(() -> Litige.ouvrir(enCours(), List.of(), CLIENT, null, DESCRIPTION, T), "motif");
            assertInvalide(() -> Litige.ouvrir(enCours(), List.of(), CLIENT, MotifLitige.NON_PAIEMENT, DESCRIPTION, T),
                "client");
            assertInvalide(() -> Litige.ouvrir(enCours(), List.of(), PRESTATAIRE, MotifLitige.PRESTATION_NON_REALISEE,
                DESCRIPTION, T), "prestataire");
        }

        @Test
        @DisplayName("description : de 20 à 1000 caractères après retrait des espaces de bord, sans caractère de contrôle")
        void description() {
            String vingt = "d".repeat(Litige.DESCRIPTION_LONGUEUR_MIN);
            String mille = "e".repeat(Litige.DESCRIPTION_LONGUEUR_MAX);

            assertThat(Litige.DESCRIPTION_LONGUEUR_MIN).isEqualTo(20);
            assertThat(Litige.DESCRIPTION_LONGUEUR_MAX).isEqualTo(1000);
            assertThat(ouvrirAvec(" " + vingt + " ").getDescription()).isEqualTo(vingt);
            assertThat(ouvrirAvec(mille).getDescription()).isEqualTo(mille);
            assertThat(ouvrirAvec("Première ligne\r\nseconde ligne\tfin").getDescription())
                .isEqualTo("Première ligne\r\nseconde ligne\tfin");
            assertInvalide(() -> ouvrirAvec(null), "description");
            assertInvalide(() -> ouvrirAvec("   "), "description");
            assertInvalide(() -> ouvrirAvec("d".repeat(19)), "20");
            assertInvalide(() -> ouvrirAvec("e".repeat(1001)), "1000");
            assertInvalide(() -> ouvrirAvec(DESCRIPTION + "\u0000"), "contrôle");
        }

        @Test
        @DisplayName("l'état de la demande est contrôlé avant la saisie : une demande annulée donne 409, pas 400")
        void etatAvantSaisie() {
            assertConflit(() -> Litige.ouvrir(demande(StatutDemande.ANNULEE, T), List.of(), CLIENT, null, "", T),
                Motif.DEMANDE_NON_ACCEPTEE);
        }

        private Litige ouvrirAvec(String description) {
            return Litige.ouvrir(enCours(), List.of(), CLIENT, MotifLitige.AUTRE, description, T);
        }
    }

    @Nested
    @DisplayName("escalader")
    class Escalader {

        @Test
        @DisplayName("la partie mise en cause saisit le médiateur à tout moment, dès l'ouverture")
        void defendeurVersMediation() {
            Litige ouvert = ouvert(T);

            Litige apres = ouvert.escalader(enCours(), PRESTATAIRE, T);

            assertThat(apres.getStatut()).isEqualTo(StatutLitige.MEDIATION);
            assertThat(apres.getMediationLe()).isEqualTo(T.withNano(123_456_000));
            assertThat(apres.getMediationDemandeePar()).isEqualTo(DEFENDEUR);
            assertThat(apres.getOuvertLe()).isEqualTo(ouvert.getOuvertLe());
            assertThat(apres.getId()).isEqualTo(LITIGE);
            assertThat(ouvert.getStatut()).as("instance immuable").isEqualTo(StatutLitige.OPEN);
        }

        @Test
        @DisplayName("l'auteur laisse 48 h à l'autre partie avant de saisir le médiateur")
        void auteurVersMediationApres48h() {
            Litige ouvert = ouvert(T);

            ConflitLitigeException trop = assertConflit(
                () -> ouvert.escalader(enCours(), CLIENT, T.plusHours(48).minusNanos(1_000)), Motif.DELAI_NON_ECOULE);
            assertThat(trop).hasMessageContaining("22/12/2026 à 09:30");

            Litige apres = ouvert.escalader(enCours(), CLIENT, T.plusHours(48));
            assertThat(apres.getStatut()).isEqualTo(StatutLitige.MEDIATION);
            assertThat(apres.getMediationDemandeePar()).isEqualTo(AUTEUR);
        }

        @ParameterizedTest(name = "par {0}")
        @ValueSource(strings = {"cccccccc-0000-0000-0000-000000000001", "aaaaaaaa-0000-0000-0000-000000000002"})
        @DisplayName("l'arbitrage se demande après 72 h de médiation, comptées depuis l'entrée en médiation")
        void versArbitrageApres72hDeMediation(String partie) {
            UUID acteur = UUID.fromString(partie);
            LocalDateTime entreeEnMediation = T.plusDays(10);
            Litige enMediation = enMediation(T, entreeEnMediation);

            assertConflit(() -> enMediation.escalader(enCours(), acteur, T.plusHours(72)), Motif.DELAI_NON_ECOULE);
            assertConflit(() -> enMediation.escalader(enCours(), acteur, entreeEnMediation.plusHours(72).minusNanos(1_000)),
                Motif.DELAI_NON_ECOULE);

            Litige apres = enMediation.escalader(enCours(), acteur, entreeEnMediation.plusHours(72));
            assertThat(apres.getStatut()).isEqualTo(StatutLitige.ARBITRATION);
            assertThat(apres.getArbitrageLe()).isEqualTo(entreeEnMediation.plusHours(72).withNano(123_456_000));
            assertThat(apres.getArbitrageDemandePar()).isEqualTo(acteur.equals(CLIENT) ? AUTEUR : DEFENDEUR);
            assertThat(apres.getMediationLe()).isEqualTo(enMediation.getMediationLe());
            assertThat(apres.getMediationDemandeePar()).isEqualTo(enMediation.getMediationDemandeePar());
        }

        @ParameterizedTest(name = "litige {0}")
        @EnumSource(value = StatutLitige.class, names = {"ARBITRATION", "RESOLVED", "CLOSED"})
        @DisplayName("après l'arbitrage, il n'y a plus d'étape : 409")
        void plusDEtape(StatutLitige statut) {
            Litige litige = litige(statut, CLIENT);

            assertConflit(() -> litige.escalader(enCours(), PRESTATAIRE, T.plusYears(1)), Motif.TRANSITION_IMPOSSIBLE);
        }

        @Test
        @DisplayName("un tiers est refusé comme si le litige n'existait pas (403)")
        void tiers() {
            assertThatThrownBy(() -> ouvert(T).escalader(enCours(), TIERS, T.plusDays(30)))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessage("Litige inaccessible");
            assertThatThrownBy(() -> ouvert(T).escalader(enCours(), null, T.plusDays(30)))
                .isInstanceOf(AccesLitigeRefuseException.class);
        }

        @Test
        @DisplayName("la demande fournie doit être celle du litige")
        void autreDemande() {
            Demande autre = enCours().toBuilder().id(UUID.randomUUID()).build();

            assertThatThrownBy(() -> ouvert(T).escalader(autre, PRESTATAIRE, T))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("prochaine escalade possible, par acteur : de quoi afficher le bouton au bon moment")
        void escaladePossibleLe() {
            Litige ouvert = ouvert(T);
            Litige enMediation = enMediation(T, T.plusDays(1));

            assertThat(ouvert.escaladePossibleLe(AUTEUR)).contains(ouvert.getOuvertLe().plusHours(48));
            assertThat(ouvert.escaladePossibleLe(DEFENDEUR)).contains(ouvert.getOuvertLe());
            assertThat(ouvert.escaladePossibleLe(ADMINISTRATEUR)).isEmpty();
            assertThat(enMediation.escaladePossibleLe(AUTEUR)).contains(enMediation.getMediationLe().plusHours(72));
            assertThat(enMediation.escaladePossibleLe(DEFENDEUR)).contains(enMediation.getMediationLe().plusHours(72));
            assertThat(enMediation.escaladePossibleLe(ADMINISTRATEUR)).isEmpty();
            for (StatutLitige statut : List.of(StatutLitige.ARBITRATION, StatutLitige.RESOLVED, StatutLitige.CLOSED)) {
                for (ActeurLitige acteur : ActeurLitige.values()) {
                    assertThat(litige(statut, CLIENT).escaladePossibleLe(acteur)).as(statut + " " + acteur).isEmpty();
                }
            }
        }
    }

    @Nested
    @DisplayName("retirer")
    class Retirer {

        @Test
        @DisplayName("l'auteur retire son signalement à tout moment tant qu'il est OPEN : CLOSED, horodaté")
        void parLAuteur() {
            Litige ouvert = ouvert(T);

            Litige clos = ouvert.retirer(enCours(), CLIENT, T.plusMinutes(5));

            assertThat(clos.getStatut()).isEqualTo(StatutLitige.CLOSED);
            assertThat(clos.getClosLe()).isEqualTo(T.plusMinutes(5).withNano(123_456_000));
            assertThat(clos.getDecision()).isEmpty();
            assertThat(ouvert.getStatut()).isEqualTo(StatutLitige.OPEN);
        }

        @Test
        @DisplayName("la partie mise en cause ne peut pas retirer le litige d'une autre (403)")
        void parLeDefendeur() {
            assertThatThrownBy(() -> ouvert(T).retirer(enCours(), PRESTATAIRE, T))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessageContaining("auteur");
        }

        @Test
        @DisplayName("un tiers est refusé comme si le litige n'existait pas (403)")
        void tiers() {
            assertThatThrownBy(() -> ouvert(T).retirer(enCours(), TIERS, T))
                .isInstanceOf(AccesLitigeRefuseException.class)
                .hasMessage("Litige inaccessible");
        }

        @ParameterizedTest(name = "litige {0}")
        @EnumSource(value = StatutLitige.class, names = {"MEDIATION", "ARBITRATION", "RESOLVED", "CLOSED"})
        @DisplayName("une fois Kartier saisi, l'auteur ne retire plus seul son litige (409)")
        void apresLeSignalement(StatutLitige statut) {
            Litige litige = litige(statut, CLIENT);

            assertConflit(() -> litige.retirer(enCours(), CLIENT, T.plusYears(1)), Motif.TRANSITION_IMPOSSIBLE);
        }
    }

    @Nested
    @DisplayName("résoudre")
    class Resoudre {

        @Test
        @DisplayName("en médiation : l'administrateur enregistre l'accord des parties ; décision complète, RESOLVED")
        void accordEnMediation() {
            Litige litige = enMediation(T, T.plusDays(1));

            Litige tranche = litige.resoudre(BeneficiaireDecision.PARTAGE, 40, MOTIVATION, ADMIN, T.plusDays(2));

            assertThat(tranche.getStatut()).isEqualTo(StatutLitige.RESOLVED);
            assertThat(tranche.getClosLe()).isEqualTo(T.plusDays(2).withNano(123_456_000));
            assertThat(tranche.getDecision()).contains(new DecisionLitige(BeneficiaireDecision.PARTAGE, 40, MOTIVATION,
                ADMIN, T.plusDays(2).withNano(123_456_000)));
            assertThat(tranche.etapeDeLaDecision()).contains(StatutLitige.MEDIATION);
            assertThat(tranche.getArbitrageLe()).isNull();
        }

        @Test
        @DisplayName("en arbitrage : décision motivée de l'administrateur")
        void sentenceEnArbitrage() {
            Litige litige = enArbitrage();

            Litige tranche = litige.resoudre(BeneficiaireDecision.CLIENT, null, MOTIVATION, ADMIN, T.plusDays(9));

            assertThat(tranche.getStatut()).isEqualTo(StatutLitige.RESOLVED);
            assertThat(tranche.getDecision()).get().extracting(DecisionLitige::partPrestatairePourcent).isEqualTo(0);
            assertThat(tranche.etapeDeLaDecision()).contains(StatutLitige.ARBITRATION);
            assertThat(tranche.getArbitrageLe()).isEqualTo(litige.getArbitrageLe());
        }

        @Test
        @DisplayName("aucune décision sans médiation préalable : un litige OPEN n'est pas tranché (409)")
        void pasDepuisLeSignalement() {
            assertConflit(() -> ouvert(T).resoudre(BeneficiaireDecision.CLIENT, null, MOTIVATION, ADMIN, T.plusDays(30)),
                Motif.TRANSITION_IMPOSSIBLE);
        }

        @ParameterizedTest(name = "litige {0}")
        @EnumSource(value = StatutLitige.class, names = {"RESOLVED", "CLOSED"})
        @DisplayName("un litige tranché ou retiré ne se tranche pas (409), et la saisie n'est pas examinée")
        void dejaDefinitif(StatutLitige statut) {
            assertConflit(() -> litige(statut, CLIENT).resoudre(null, null, "", ADMIN, T), Motif.TRANSITION_IMPOSSIBLE);
        }

        @Test
        @DisplayName("décision invalide : 400, le litige reste en arbitrage")
        void decisionInvalide() {
            Litige litige = enArbitrage();

            assertInvalide(() -> litige.resoudre(BeneficiaireDecision.PARTAGE, null, MOTIVATION, ADMIN, T.plusDays(9)), "part");
            assertInvalide(() -> litige.resoudre(BeneficiaireDecision.CLIENT, null, "Trop court", ADMIN, T.plusDays(9)),
                "motivation");
            assertThat(litige.getStatut()).isEqualTo(StatutLitige.ARBITRATION);
        }

        @Test
        @DisplayName("seul un litige tranché a une étape de décision")
        void etapeDeDecisionAbsente() {
            for (StatutLitige statut : List.of(StatutLitige.OPEN, StatutLitige.MEDIATION, StatutLitige.ARBITRATION,
                StatutLitige.CLOSED)) {
                assertThat(litige(statut, CLIENT).etapeDeLaDecision()).as(statut.name()).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("parties")
    class Parties {

        @Test
        @DisplayName("l'auteur, la partie mise en cause, et personne d'autre")
        void acteurs() {
            Litige duClient = ouvert(T);
            Litige duPrestataire = duClient.toBuilder().auteurId(PRESTATAIRE).roleAuteur(ParticipantDemande.PRESTATAIRE).build();

            assertThat(duClient.acteurDe(enCours(), CLIENT)).contains(AUTEUR);
            assertThat(duClient.acteurDe(enCours(), PRESTATAIRE)).contains(DEFENDEUR);
            assertThat(duClient.acteurDe(enCours(), TIERS)).isEmpty();
            assertThat(duClient.acteurDe(enCours(), ADMIN)).isEmpty();
            assertThat(duClient.acteurDe(enCours(), null)).isEmpty();
            assertThat(duPrestataire.acteurDe(enCours(), PRESTATAIRE)).contains(AUTEUR);
            assertThat(duPrestataire.acteurDe(enCours(), CLIENT)).contains(DEFENDEUR);
        }

        @Test
        @DisplayName("la partie mise en cause est l'autre participant de la demande")
        void defendeur() {
            Litige duClient = ouvert(T);
            Litige duPrestataire = duClient.toBuilder().auteurId(PRESTATAIRE).roleAuteur(ParticipantDemande.PRESTATAIRE).build();

            assertThat(duClient.defendeurId(enCours())).contains(PRESTATAIRE);
            assertThat(duPrestataire.defendeurId(enCours())).contains(CLIENT);
            assertThat(duClient.defendeurId(enCours().toBuilder().prestataireId(null).build())).isEmpty();
        }

        @Test
        @DisplayName("fin du délai de signalement : clôture + 7 jours pour une demande terminée, aucune sinon")
        void finDuDelaiDeSignalement() {
            assertThat(Litige.finDuDelaiDeSignalement(terminee(T))).contains(T.plusDays(7));
            assertThat(Litige.finDuDelaiDeSignalement(enCours())).isEmpty();
            assertThat(Litige.finDuDelaiDeSignalement(demande(StatutDemande.OUVERTE, T))).isEmpty();
        }

        @Test
        @DisplayName("début de l'étape en cours : ouverture, entrée en médiation, en arbitrage, ou clôture")
        void debutDeLEtape() {
            Litige enArbitrage = enArbitrage();

            assertThat(ouvert(T).debutDeLEtape()).isEqualTo(ouvert(T).getOuvertLe());
            assertThat(enMediation(T, T.plusDays(1)).debutDeLEtape()).isEqualTo(T.plusDays(1));
            assertThat(enArbitrage.debutDeLEtape()).isEqualTo(enArbitrage.getArbitrageLe());
            assertThat(litige(StatutLitige.CLOSED, CLIENT).debutDeLEtape())
                .isEqualTo(litige(StatutLitige.CLOSED, CLIENT).getClosLe());
        }
    }

    @Test
    @DisplayName("toBuilder recopie tous les champs")
    void toBuilderRecopieTout() {
        Litige complet = enArbitrage().resoudre(BeneficiaireDecision.PARTAGE, 25, MOTIVATION, ADMIN, T.plusDays(9));

        assertThat(complet.toBuilder().build()).usingRecursiveComparison().isEqualTo(complet);
        assertThat(complet).hasNoNullFieldsOrProperties();
    }

    // --- Données -----------------------------------------------------------------------------------------------

    private static Demande enCours() {
        return demande(StatutDemande.EN_COURS, T.minusDays(2));
    }

    private static Demande terminee(LocalDateTime clotureLe) {
        return demande(StatutDemande.TERMINEE, clotureLe);
    }

    private static Demande demande(StatutDemande statut, LocalDateTime majLe) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Chauffe-eau qui fuit")
            .statut(statut)
            .createdAt(T.minusDays(30))
            .updatedAt(majLe)
            .build();
    }

    /** Litige du client, ouvert à {@code ouvertLe}. */
    private static Litige ouvert(LocalDateTime ouvertLe) {
        return Litige.builder()
            .id(LITIGE)
            .demandeId(DEMANDE)
            .auteurId(CLIENT)
            .roleAuteur(ParticipantDemande.CLIENT)
            .motif(MotifLitige.PRESTATION_NON_CONFORME)
            .description(DESCRIPTION)
            .statut(StatutLitige.OPEN)
            .ouvertLe(ouvertLe.withNano(123_456_000))
            .build();
    }

    private static Litige enMediation(LocalDateTime ouvertLe, LocalDateTime mediationLe) {
        return ouvert(ouvertLe).toBuilder()
            .statut(StatutLitige.MEDIATION)
            .mediationLe(mediationLe)
            .mediationDemandeePar(DEFENDEUR)
            .build();
    }

    private static Litige enArbitrage() {
        return enMediation(T, T.plusDays(1)).toBuilder()
            .statut(StatutLitige.ARBITRATION)
            .arbitrageLe(T.plusDays(4))
            .arbitrageDemandePar(AUTEUR)
            .build();
    }

    /** Litige de {@code auteur} au statut donné, avec les dates de ses étapes franchies. */
    private static Litige litige(StatutLitige statut, UUID auteur) {
        ParticipantDemande role = auteur.equals(CLIENT) ? ParticipantDemande.CLIENT : ParticipantDemande.PRESTATAIRE;
        Litige.Builder base = ouvert(T).toBuilder().id(UUID.randomUUID()).auteurId(auteur).roleAuteur(role).statut(statut);
        return switch (statut) {
            case OPEN -> base.build();
            case MEDIATION -> base.mediationLe(T.plusDays(1)).mediationDemandeePar(DEFENDEUR).build();
            case ARBITRATION -> base.mediationLe(T.plusDays(1)).mediationDemandeePar(DEFENDEUR)
                .arbitrageLe(T.plusDays(4)).arbitrageDemandePar(AUTEUR).build();
            case RESOLVED -> base.mediationLe(T.plusDays(1)).mediationDemandeePar(DEFENDEUR).closLe(T.plusDays(2))
                .decision(new DecisionLitige(BeneficiaireDecision.PRESTATAIRE, 100, MOTIVATION, ADMIN, T.plusDays(2)))
                .build();
            case CLOSED -> base.closLe(T.plusHours(1)).build();
        };
    }

    private static ConflitLitigeException assertConflit(Runnable action, Motif motif) {
        try {
            action.run();
        } catch (ConflitLitigeException conflit) {
            assertThat(conflit.getMotif()).isEqualTo(motif);
            exigerMessagePresentable(conflit.getMessage());
            return conflit;
        }
        throw new AssertionError("ConflitLitigeException " + motif + " attendue");
    }

    /**
     * Tout conflit a un message présentable (#28) : aucun nom technique de statut (« RESOLVED », « EN_COURS »…), que
     * l'utilisateur lirait tel quel.
     */
    private static void exigerMessagePresentable(String message) {
        java.util.stream.Stream.of(StatutLitige.values(), com.kartier.domain.model.StatutDemande.values(),
                com.kartier.domain.model.sequestre.StatutSequestre.values())
            .flatMap(java.util.Arrays::stream)
            .forEach(statut -> assertThat(message).as("message « %s »", message)
                .doesNotContainPattern("\\b" + statut.name() + "\\b"));
    }

    private static void assertInvalide(Runnable action, String fragment) {
        assertThatThrownBy(action::run)
            .isInstanceOf(LitigeInvalideException.class)
            .hasMessageContaining(fragment);
    }
}

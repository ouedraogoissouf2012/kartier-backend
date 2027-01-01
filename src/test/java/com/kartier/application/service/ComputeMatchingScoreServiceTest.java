package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryBilanLitiges;
import com.kartier.application.fake.InMemoryCandidatsServices;
import com.kartier.application.fake.InMemoryCollaborations;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ComputeMatchingScoreUseCase.Query;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.RayonRechercheInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.matching.ResultatMetriqueMatching;
import com.kartier.domain.model.matching.ServiceClasse;
import com.kartier.domain.model.matching.StatutMetriqueMatching;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.kartier.domain.model.matching.MetriqueMatching.DISPONIBILITE;
import static com.kartier.domain.model.matching.MetriqueMatching.DISTANCE;
import static com.kartier.domain.model.matching.MetriqueMatching.HISTORIQUE;
import static com.kartier.domain.model.matching.MetriqueMatching.TRUST_SCORE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Recherche classée par score de matching (#13) : les candidats du rayon, les sources de chaque métrique lues par lot
 * (une lecture par source, quel que soit le nombre de résultats), le score calculé par le domaine, l'ordre et la limite
 * de 50. Chaque score attendu est calculé à la main.
 */
class ComputeMatchingScoreServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID AUTRE_CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000002");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 9, 0);
    private static final double LAT = 5.35;
    private static final double LON = -3.98;

    private InMemoryCandidatsServices candidats;
    private InMemoryProfileStore evaluations;
    private InMemoryDemandeStore demandes;
    private InMemoryLitigeStore litiges;
    private InMemoryBilanLitiges bilanLitiges;
    private InMemoryCollaborations collaborations;
    private HorlogeDeTest horloge;
    private ComputeMatchingScoreService service;

    @BeforeEach
    void setUp() {
        candidats = new InMemoryCandidatsServices();
        evaluations = new InMemoryProfileStore();
        demandes = new InMemoryDemandeStore();
        collaborations = new InMemoryCollaborations(demandes, evaluations);
        horloge = new HorlogeDeTest(MAINTENANT);
        litiges = new InMemoryLitigeStore();
        bilanLitiges = new InMemoryBilanLitiges(demandes, litiges);
        service = new ComputeMatchingScoreService(candidats, evaluations, demandes, bilanLitiges, collaborations, horloge);
    }

    @Test
    @DisplayName("profils contrastés dans 5 km : déjà employé 69,6 ; loin mais excellent 62,5 ; proche mal noté 60,5 ; chargé 58,0 ; nouveau 53,5")
    void profilsContrastes() {
        // Proche mais mal noté : 0,5 km (35 × 0,9 = 31,5) ; notes 1, 1, 1 et 3 terminées, non vérifié :
        // trust = 100 × (30 × 0 + 25 × 1) / 70 = 35,7 → 36 (25 × 0,36 = 9) ; libre (20) ; aucune collaboration. 60,5.
        UUID procheMalNote = prestataire("11111111-0000-0000-0000-000000000001");
        historique(procheMalNote, 1, 3);
        UUID sProche = service("aaaaaaaa-0000-0000-0000-000000000001", procheMalNote, 0.5, false);
        // Loin mais excellent : 2,5 km (17,5) ; notes 5, 5, 5, 3 terminées, vérifié : trust 100 (25) ; libre. 62,5.
        UUID excellent = prestataire("11111111-0000-0000-0000-000000000002");
        historique(excellent, 5, 3);
        UUID sExcellent = service("aaaaaaaa-0000-0000-0000-000000000002", excellent, 2.5, true);
        // Chargé : 1 km (28) ; trust 100 (25) ; 3 demandes en cours : 20 × 1/4 = 5. 58,0.
        UUID charge = prestataire("11111111-0000-0000-0000-000000000003");
        historique(charge, 5, 3);
        IntStream.range(0, 3).forEach(i -> demande(AUTRE_CLIENT, charge, StatutDemande.EN_COURS));
        UUID sCharge = service("aaaaaaaa-0000-0000-0000-000000000003", charge, 1.0, true);
        // Nouveau, sans historique : 2 km (21) ; trust non calculé, neutre (12,5) ; libre (20). 53,5.
        UUID nouveau = prestataire("11111111-0000-0000-0000-000000000004");
        UUID sNouveau = service("aaaaaaaa-0000-0000-0000-000000000004", nouveau, 2.0, true);
        // Déjà employé deux fois par ce client : 3 km (14) ; notes 4, 4, 4 et 3 terminées, vérifié :
        // trust = 100 × (30 × 3/4 + 25 + 15) / 70 = 89,3 → 89 (22,25) ; libre (20) ; 2 collaborations : 20 × 2/3.
        // 14 + 22,25 + 20 + 13,333 = 69,583 → 69,6.
        UUID connu = prestataire("11111111-0000-0000-0000-000000000005");
        noteSur(demande(CLIENT, connu, StatutDemande.TERMINEE), CLIENT, connu, 4, MAINTENANT.minusDays(1));
        noteSur(demande(CLIENT, connu, StatutDemande.TERMINEE), CLIENT, connu, 4, MAINTENANT.minusDays(1));
        noteSur(demande(AUTRE_CLIENT, connu, StatutDemande.TERMINEE), AUTRE_CLIENT, connu, 4, MAINTENANT.minusDays(1));
        UUID sConnu = service("aaaaaaaa-0000-0000-0000-000000000005", connu, 3.0, true);

        List<ServiceClasse> resultats = rechercher(5.0);

        assertThat(resultats).extracting(r -> r.service().getId()).containsExactly(sConnu, sExcellent, sProche, sCharge, sNouveau);
        assertThat(resultats).extracting(r -> r.score().score()).containsExactly(
            new BigDecimal("69.6"), new BigDecimal("62.5"), new BigDecimal("60.5"), new BigDecimal("58.0"), new BigDecimal("53.5"));
        assertThat(resultats.get(0).score().metriques()).containsExactly(
            ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("40.0")),
            ResultatMetriqueMatching.mesuree(TRUST_SCORE, new BigDecimal("89.0")),
            ResultatMetriqueMatching.mesuree(DISPONIBILITE, new BigDecimal("100.0")),
            ResultatMetriqueMatching.mesuree(HISTORIQUE, new BigDecimal("66.7")));
        assertThat(resultats.get(2).score().resultatDe(TRUST_SCORE).valeur()).isEqualTo(new BigDecimal("36.0"));
        assertThat(resultats.get(3).criteres().demandesEnCours()).isEqualTo(3);
        assertThat(resultats.get(4).score().resultatDe(TRUST_SCORE))
            .isEqualTo(ResultatMetriqueMatching.neutre(TRUST_SCORE, new BigDecimal("50.0")));
        assertThat(resultats.get(4).score().resultatDe(TRUST_SCORE).statut()).isEqualTo(StatutMetriqueMatching.NEUTRE);
    }

    @Test
    @DisplayName("le trust du classement est celui de GET /prestataires/{id}/trust-score, litiges (#9) compris, pour chaque prestataire")
    void memeTrustQueLeTrustScore() {
        InMemoryUserStore users = new InMemoryUserStore();
        ComputeTrustScoreService trustScore = new ComputeTrustScoreService(users, evaluations, demandes, bilanLitiges, horloge);
        // Notes 4, 4, 4, 4 (3/4) ; 8 terminées, 1 annulée (8/9) ; vérifié ; litiges : 3 prestations propres au délai
        // écoulé et 1 litige perdu, (400 − 100) / 400 = 3/4. 100 × (22,5 + 25 × 8/9 + 15 + 15 × 3/4) / 85 = 83,5 → 83
        // (85 si les litiges étaient ignorés).
        UUID perdant = prestataire("11111111-0000-0000-0000-000000000001");
        historique(perdant, 4, 4);
        demande(AUTRE_CLIENT, perdant, StatutDemande.ANNULEE);
        for (int i = 0; i < 3; i++) {
            demande(AUTRE_CLIENT, perdant, StatutDemande.TERMINEE, MAINTENANT.minusDays(8));
        }
        trancher(litigeDuClient(demande(AUTRE_CLIENT, perdant, StatutDemande.TERMINEE, MAINTENANT.minusDays(8))),
            BeneficiaireDecision.CLIENT, 0);
        users.existe(Utilisateurs.prestataire(perdant));
        service("aaaaaaaa-0000-0000-0000-000000000001", perdant, 1.0, true);
        // Notes 2 × 5 (1/4) ; 8 terminées ; non vérifié ; 3 prestations propres au délai écoulé (1) :
        // 100 × (7,5 + 25 + 0 + 15) / 85 = 55,9 → 56 (46 sans les litiges).
        UUID nonVerifie = prestataire("11111111-0000-0000-0000-000000000002");
        historique(nonVerifie, 2, 5);
        for (int i = 0; i < 3; i++) {
            demande(AUTRE_CLIENT, nonVerifie, StatutDemande.TERMINEE, MAINTENANT.minusDays(10));
        }
        users.existe(Utilisateurs.prestataire(nonVerifie).toBuilder().verifie(false).build());
        service("aaaaaaaa-0000-0000-0000-000000000002", nonVerifie, 1.0, false);
        // Un litige seulement ouvert ne compte pas : aucune prestation dont l'issue est connue, trust 100.
        UUID signale = prestataire("11111111-0000-0000-0000-000000000003");
        historique(signale, 5, 3);
        litigeDuClient(demande(AUTRE_CLIENT, signale, StatutDemande.TERMINEE, MAINTENANT.minusDays(8)));
        users.existe(Utilisateurs.prestataire(signale));
        service("aaaaaaaa-0000-0000-0000-000000000003", signale, 1.0, true);

        List<ServiceClasse> resultats = rechercher(5.0);

        assertThat(resultats).extracting(r -> r.service().getPrestataireId()).containsExactlyInAnyOrder(perdant, nonVerifie, signale);
        assertThat(resultats).extracting(r -> r.criteres().trustScore().score()).containsExactlyInAnyOrder(83, 56, 100);
        for (ServiceClasse resultat : resultats) {
            int attendu = trustScore.execute(resultat.service().getPrestataireId()).score();
            assertThat(resultat.criteres().trustScore()).isEqualTo(trustScore.execute(resultat.service().getPrestataireId()));
            assertThat(resultat.score().resultatDe(TRUST_SCORE).valeur()).isEqualTo(BigDecimal.valueOf(attendu).setScale(1));
        }
    }

    @Test
    @DisplayName("une seule lecture par source, quel que soit le nombre de résultats : 30 prestataires, 3 lots de 30 identifiants")
    void uneLectureParSource() {
        Set<UUID> prestataires = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            UUID prestataire = UUID.randomUUID();
            prestataires.add(prestataire);
            historique(prestataire, 1 + i % 5, i % 4);
            service(UUID.randomUUID().toString(), prestataire, 0.1 * i, i % 2 == 0);
        }

        assertThat(rechercher(5.0)).hasSize(30);

        assertThat(evaluations.lotsStatistiques()).singleElement()
            .isEqualTo(new InMemoryProfileStore.LotStatistiques(prestataires, MAINTENANT));
        assertThat(demandes.lotsActivite()).containsExactly(prestataires);
        assertThat(bilanLitiges.lots()).containsExactly(new InMemoryBilanLitiges.Lot(prestataires, MAINTENANT.minusDays(7)));
        assertThat(collaborations.lots()).containsExactly(new InMemoryCollaborations.Lot(CLIENT, prestataires));
        assertThat(candidats.recherches()).hasSize(1);
    }

    @Test
    @DisplayName("deux services du même prestataire : un seul identifiant par lot, le même trust pour les deux")
    void plusieursServicesDuMemePrestataire() {
        UUID prestataire = prestataire("11111111-0000-0000-0000-000000000001");
        historique(prestataire, 5, 3);
        service("aaaaaaaa-0000-0000-0000-000000000001", prestataire, 1.0, true);
        service("aaaaaaaa-0000-0000-0000-000000000002", prestataire, 1.0, true);

        List<ServiceClasse> resultats = rechercher(5.0);

        assertThat(resultats).hasSize(2);
        assertThat(resultats).extracting(r -> r.score().score()).containsOnly(new BigDecimal("73.0"));
        assertThat(demandes.lotsActivite()).containsExactly(Set.of(prestataire));
    }

    @Test
    @DisplayName("aucun candidat : aucune autre lecture, aucun résultat")
    void aucunCandidat() {
        assertThat(rechercher(5.0)).isEmpty();

        assertThat(evaluations.lotsStatistiques()).isEmpty();
        assertThat(demandes.lotsActivite()).isEmpty();
        assertThat(bilanLitiges.lots()).isEmpty();
        assertThat(collaborations.lots()).isEmpty();
    }

    @Test
    @DisplayName("double aveugle (#7) : une note pas encore révélée n'entre pas dans le trust ; révélée, elle y entre")
    void noteNonRevelee() {
        UUID prestataire = prestataire("11111111-0000-0000-0000-000000000001");
        historique(prestataire, 5, 3);
        noteSur(demande(AUTRE_CLIENT, prestataire, StatutDemande.TERMINEE), AUTRE_CLIENT, prestataire, 1, MAINTENANT.plusHours(1));
        service("aaaaaaaa-0000-0000-0000-000000000001", prestataire, 0.0, true);

        // Notes 5, 5, 5 révélées, 4 terminées, vérifié : trust 100.
        assertThat(rechercher(5.0).get(0).score().resultatDe(TRUST_SCORE).valeur()).isEqualTo(new BigDecimal("100.0"));

        horloge.regler(MAINTENANT.plusHours(1));
        // Notes 5, 5, 5, 1 : (16 − 4) / 16 = 3/4 ; trust = 100 × (22,5 + 25 + 15) / 70 = 89,3 → 89.
        assertThat(rechercher(5.0).get(0).score().resultatDe(TRUST_SCORE).valeur()).isEqualTo(new BigDecimal("89.0"));
        assertThat(evaluations.lotsStatistiques()).extracting(InMemoryProfileStore.LotStatistiques::instant)
            .containsExactly(MAINTENANT, MAINTENANT.plusHours(1));
    }

    @Test
    @DisplayName("historique du client qui cherche : demandes terminées avec lui, sauf celles qu'il a notées 1 ou 2, même non révélées")
    void historiqueDuClient() {
        UUID prestataire = prestataire("11111111-0000-0000-0000-000000000001");
        demande(CLIENT, prestataire, StatutDemande.TERMINEE);
        noteSur(demande(CLIENT, prestataire, StatutDemande.TERMINEE), CLIENT, prestataire, 3, MAINTENANT.minusDays(1));
        noteSur(demande(CLIENT, prestataire, StatutDemande.TERMINEE), CLIENT, prestataire, 2, MAINTENANT.plusDays(2));
        noteSur(demande(CLIENT, prestataire, StatutDemande.TERMINEE), CLIENT, prestataire, 1, MAINTENANT.minusDays(1));
        demande(CLIENT, prestataire, StatutDemande.EN_COURS);
        demande(CLIENT, prestataire, StatutDemande.ANNULEE);
        demande(CLIENT, prestataire, StatutDemande.OUVERTE);
        demande(AUTRE_CLIENT, prestataire, StatutDemande.TERMINEE);
        service("aaaaaaaa-0000-0000-0000-000000000001", prestataire, 0.0, true);

        ServiceClasse pourLeClient = rechercherPour(CLIENT, 5.0).get(0);
        ServiceClasse pourUnInconnu = rechercherPour(UUID.randomUUID(), 5.0).get(0);

        // Non notée et notée 3 : 2 collaborations réussies (2/3). Notée 2 (cachée) et 1 : écartées.
        assertThat(pourLeClient.criteres().collaborations()).isEqualTo(2);
        assertThat(pourLeClient.score().resultatDe(HISTORIQUE).valeur()).isEqualTo(new BigDecimal("66.7"));
        assertThat(pourLeClient.criteres().demandesEnCours()).isEqualTo(1);
        assertThat(pourUnInconnu.criteres().collaborations()).isZero();
    }

    @Test
    @DisplayName("ne trahit pas la pertinence : parmi 60 candidats, les 10 plus éloignés mais excellents sont en tête des 50")
    void pertinenceAuDelaDesCinquanteProches() {
        // 50 médiocres de 1,00 à 1,49 km (notes de 1, non vérifiés : trust 36) : au mieux 28 + 9 + 20 = 57,0.
        // 10 excellents de 1,50 à 1,59 km (trust 100) : au moins 35 × 0,682 + 25 + 20 = 68,9.
        List<UUID> excellents = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            UUID prestataire = UUID.randomUUID();
            UUID id = UUID.fromString(String.format("aaaaaaaa-0000-0000-0000-%012d", i));
            boolean excellent = i >= 50;
            historique(prestataire, excellent ? 5 : 1, 3);
            if (excellent) {
                excellents.add(id);
            }
            service(id.toString(), prestataire, excellent ? 1.5 + 0.01 * (i - 50) : 1.0 + 0.01 * i, excellent);
        }

        List<ServiceClasse> resultats = rechercher(5.0);

        assertThat(resultats).hasSize(50);
        assertThat(resultats.subList(0, 10)).extracting(r -> r.service().getId()).containsExactlyInAnyOrderElementsOf(excellents);
        assertThat(candidats.recherches()).singleElement()
            .extracting(InMemoryCandidatsServices.Recherche::limite).isEqualTo(ComputeMatchingScoreService.CANDIDATS_MAX);
        assertThat(ComputeMatchingScoreService.CANDIDATS_MAX).isEqualTo(500);
    }

    @Test
    @DisplayName("position, rayon et catégorie transmis à la recherche des candidats")
    void transmetLaRecherche() {
        service.execute(new Query(CLIENT, LAT, LON, 12.5, CategorieService.PLOMBERIE));

        assertThat(candidats.recherches()).singleElement().satisfies(recherche -> {
            assertThat(recherche.position()).isEqualTo(new GeoLocation(LAT, LON));
            assertThat(recherche.rayon().km()).isEqualTo(12.5);
            assertThat(recherche.categorie()).isEqualTo(CategorieService.PLOMBERIE);
        });
    }

    @Test
    @DisplayName("rayon maximal (50 km) : retenu pour le filtre comme pour la distance (#33)")
    void rayonMaximal() {
        UUID prestataire = prestataire("11111111-0000-0000-0000-000000000001");
        service("aaaaaaaa-0000-0000-0000-000000000001", prestataire, 25.0, true);

        List<ServiceClasse> resultats = service.execute(new Query(CLIENT, LAT, LON, 50.0, null));

        assertThat(candidats.recherches()).singleElement().satisfies(recherche -> {
            assertThat(recherche.rayon().km()).isEqualTo(50.0);
            assertThat(recherche.categorie()).isNull();
        });
        assertThat(resultats.get(0).score().resultatDe(DISTANCE).valeur()).isEqualTo(new BigDecimal("50.0"));
    }

    @ParameterizedTest(name = "rayon {0}")
    @ValueSource(doubles = {0.0, -0.0, -3.0, 50.000001, 20015.0})
    @DisplayName("rayon nul, négatif ou au-delà de 50 km : refusé (400) avant toute lecture, jamais remplacé par 5 km (#33)")
    void rayonHorsBornes(double rayon) {
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, LAT, LON, rayon, null)))
            .isInstanceOf(RayonRechercheInvalideException.class);

        assertThat(candidats.recherches()).isEmpty();
    }

    @Test
    @DisplayName("coordonnées hors bornes ou non finies, rayon non fini : refusés (400) avant toute lecture")
    void entreesInvalides() {
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, 91.0, LON, 5.0, null))).isInstanceOf(CoordonneesInvalidesException.class);
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, LAT, Double.NaN, 5.0, null))).isInstanceOf(CoordonneesInvalidesException.class);
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, LAT, LON, Double.NaN, null))).isInstanceOf(RayonRechercheInvalideException.class);
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, LAT, LON, Double.POSITIVE_INFINITY, null)))
            .isInstanceOf(RayonRechercheInvalideException.class);

        assertThat(candidats.recherches()).isEmpty();
    }

    @Test
    @DisplayName("une source qui omet un prestataire demandé : erreur franche, jamais une valeur inventée")
    void sourceIncomplete() {
        UUID prestataire = prestataire("11111111-0000-0000-0000-000000000001");
        service("aaaaaaaa-0000-0000-0000-000000000001", prestataire, 1.0, true);
        ComputeMatchingScoreService incomplet = new ComputeMatchingScoreService(candidats, evaluations, demandes, bilanLitiges,
            (client, prestataires) -> Map.of(), horloge);

        assertThatThrownBy(() -> incomplet.execute(new Query(CLIENT, LAT, LON, 5.0, null)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(prestataire.toString());
    }

    private List<ServiceClasse> rechercher(double rayon) {
        return rechercherPour(CLIENT, rayon);
    }

    private List<ServiceClasse> rechercherPour(UUID client, double rayon) {
        return service.execute(new Query(client, LAT, LON, rayon, null));
    }

    private static UUID prestataire(String id) {
        return UUID.fromString(id);
    }

    private UUID service(String id, UUID prestataire, double distanceKm, boolean verifie) {
        UUID serviceId = UUID.fromString(id);
        candidats.existe(ServiceOffert.builder()
            .id(serviceId)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Plomberie " + id)
            .disponible(true)
            .prestataireVerifie(verifie)
            .distanceKm(distanceKm)
            .build());
        return serviceId;
    }

    /** {@code nombre} demandes terminées par d'autres clients, chacune notée {@code note} et révélée la veille. */
    private void historique(UUID prestataire, int note, int nombre) {
        for (int i = 0; i < nombre; i++) {
            noteSur(demande(AUTRE_CLIENT, prestataire, StatutDemande.TERMINEE), AUTRE_CLIENT, prestataire, note, MAINTENANT.minusDays(1));
        }
    }

    private UUID demande(UUID client, UUID prestataire, StatutDemande statut) {
        return demande(client, prestataire, statut, MAINTENANT.minusDays(2));
    }

    /** Demande mise à jour (close, si elle est terminée) à {@code majLe}. */
    private UUID demande(UUID client, UUID prestataire, StatutDemande statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        demandes.existe(Demande.builder()
            .id(id)
            .clientId(client)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite")
            .statut(statut)
            .createdAt(majLe.minusDays(3))
            .updatedAt(majLe)
            .build());
        return id;
    }

    /** Litige ouvert par le client de la demande, six jours avant {@link #MAINTENANT}. */
    private Litige litigeDuClient(UUID demandeId) {
        Demande demande = demandes.findById(demandeId).orElseThrow();
        Litige ouvert = Litiges.ouvert(UUID.randomUUID(), demande, demande.getClientId(), MAINTENANT.minusDays(6));
        litiges.existe(ouvert);
        return ouvert;
    }

    private void trancher(Litige ouvert, BeneficiaireDecision enFaveurDe, int partPrestataire) {
        litiges.modifieEnBase(Litiges.tranche(Litiges.enMediation(ouvert, MAINTENANT.minusDays(5)), enFaveurDe, partPrestataire,
            UUID.fromString("adadadad-0000-0000-0000-000000000001"), MAINTENANT.minusDays(4)));
    }

    private void noteSur(UUID demande, UUID evaluateur, UUID evalue, int note, LocalDateTime revelation) {
        evaluations.existe(Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(demande)
            .evaluateurId(evaluateur)
            .evalueId(evalue)
            .note(note)
            .createdAt(MAINTENANT.minusDays(2))
            .revealedAt(revelation)
            .build());
    }
}

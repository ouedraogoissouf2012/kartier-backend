package com.kartier.application.service;

import com.kartier.application.port.in.ComputeMatchingScoreUseCase;
import com.kartier.application.port.out.LoadActiviteDemandesPort;
import com.kartier.application.port.out.LoadBilanLitigesParLotPort;
import com.kartier.application.port.out.LoadCollaborationsPort;
import com.kartier.application.port.out.LoadServicePort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsParLotPort;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.ActiviteDemandes;
import com.kartier.domain.model.matching.ClassementMatching;
import com.kartier.domain.model.matching.CriteresMatching;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.model.matching.ServiceClasse;
import com.kartier.domain.model.trustscore.BilanLitiges;
import com.kartier.domain.model.trustscore.CalculTrustScore;
import com.kartier.domain.model.trustscore.DonneesTrustScore;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.domain.model.trustscore.TrustScore;
import com.kartier.domain.vo.GeoLocation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Recherche classée par score de matching (#13). Le calcul appartient au domaine ({@code CalculMatchingScore},
 * {@code CalculTrustScore}, {@link ClassementMatching}) ; ce service réunit ses sources, en un nombre de lectures
 * <b>constant</b>, indépendant du nombre de résultats :
 * <ol>
 *   <li>les candidats du rayon ({@link LoadServicePort}), avec la distance et la vérification de chaque prestataire ;</li>
 *   <li>les évaluations reçues et déjà révélées (#7) de tous leurs prestataires, en un lot ;</li>
 *   <li>leurs demandes par statut (complétion du Trust Score, charge en cours), en un lot ;</li>
 *   <li>leurs litiges (#9), à la même limite de clôture que le Trust Score unitaire, en un lot ;</li>
 *   <li>leurs collaborations réussies avec le client qui cherche, en un lot.</li>
 * </ol>
 * Cinq requêtes en tout, une seule s'il n'y a aucun candidat. Le Trust Score de chaque prestataire est tiré des mêmes
 * données que celui de {@code GET /prestataires/{id}/trust-score} ({@link DonneesTrustScore}) : il lui est identique.
 *
 * <h2>Candidats : les {@value #CANDIDATS_MAX} plus proches, puis les 50 meilleurs scores</h2>
 * Le score est calculé sur tous les candidats du rayon, dans la limite des {@value #CANDIDATS_MAX} plus proches, et
 * seuls les {@value ClassementMatching#RESULTATS_MAX} meilleurs sont renvoyés. Avant #13, la requête gardait les 50
 * plus proches : un prestataire excellent au-delà du 50e n'aurait jamais été noté. Le plafond ne borne plus que le coût
 * d'une recherche ; il n'écarte un candidat que si le rayon en contient plus de {@value #CANDIDATS_MAX}, et l'adapter
 * le journalise alors.
 *
 * <p>L'instant de lecture vient de l'horloge injectée : une note est comptée dès sa révélation, pas avant.
 */
@Service
@Transactional(readOnly = true)
public class ComputeMatchingScoreService implements ComputeMatchingScoreUseCase {

    /** Candidats notés au plus par recherche : les plus proches du rayon. */
    static final int CANDIDATS_MAX = 500;

    private final LoadServicePort loadServicePort;
    private final LoadStatistiquesEvaluationsParLotPort loadStatistiquesEvaluationsParLotPort;
    private final LoadActiviteDemandesPort loadActiviteDemandesPort;
    private final LoadBilanLitigesParLotPort loadBilanLitigesParLotPort;
    private final LoadCollaborationsPort loadCollaborationsPort;
    private final Clock horloge;

    public ComputeMatchingScoreService(LoadServicePort loadServicePort,
                                       LoadStatistiquesEvaluationsParLotPort loadStatistiquesEvaluationsParLotPort,
                                       LoadActiviteDemandesPort loadActiviteDemandesPort,
                                       LoadBilanLitigesParLotPort loadBilanLitigesParLotPort,
                                       LoadCollaborationsPort loadCollaborationsPort,
                                       Clock horloge) {
        this.loadServicePort = loadServicePort;
        this.loadStatistiquesEvaluationsParLotPort = loadStatistiquesEvaluationsParLotPort;
        this.loadActiviteDemandesPort = loadActiviteDemandesPort;
        this.loadBilanLitigesParLotPort = loadBilanLitigesParLotPort;
        this.loadCollaborationsPort = loadCollaborationsPort;
        this.horloge = horloge;
    }

    @Override
    public List<ServiceClasse> execute(Query query) {
        Objects.requireNonNull(query.clientId(), "clientId");
        GeoLocation position = new GeoLocation(query.latitude(), query.longitude());
        RayonRecherche rayon = RayonRecherche.demande(query.rayonKm());

        List<ServiceOffert> candidats = loadServicePort.findCandidats(position, rayon, query.categorie(), CANDIDATS_MAX);
        if (candidats.isEmpty()) {
            return List.of();
        }
        Set<UUID> prestataires = new LinkedHashSet<>();
        candidats.forEach(candidat -> prestataires.add(candidat.getPrestataireId()));

        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Map<UUID, StatistiquesEvaluations> evaluations =
            loadStatistiquesEvaluationsParLotPort.loadReveleesRecuesParLot(prestataires, maintenant);
        Map<UUID, ActiviteDemandes> activites = loadActiviteDemandesPort.loadPourPrestataires(prestataires);
        Map<UUID, BilanLitiges> litiges = loadBilanLitigesParLotPort.loadPourPrestataires(prestataires,
            DonneesTrustScore.clotureLitigesAuPlusTard(maintenant));
        Map<UUID, Long> collaborations = loadCollaborationsPort.compterReussies(query.clientId(), prestataires);

        Map<UUID, TrustScore> trustScores = new HashMap<>();
        List<ServiceClasse> classes = candidats.stream().map(candidat -> {
            UUID prestataire = candidat.getPrestataireId();
            ActiviteDemandes activite = exiger(activites, prestataire, "demandes");
            TrustScore trustScore = trustScores.computeIfAbsent(prestataire, id -> CalculTrustScore.calculer(
                new DonneesTrustScore(exiger(evaluations, id, "évaluations"), activite.bilan(), candidat.isPrestataireVerifie(),
                    exiger(litiges, id, "litiges")).mesures()));
            return ServiceClasse.noter(candidat, new CriteresMatching(candidat.getDistanceKm(), rayon, trustScore,
                activite.enCours(), exiger(collaborations, prestataire, "collaborations")));
        }).toList();
        return ClassementMatching.classer(classes);
    }

    /** Une source lue par lot rend une entrée par prestataire demandé : une absence est un défaut, pas un zéro. */
    private static <V> V exiger(Map<UUID, V> parPrestataire, UUID prestataire, String source) {
        V valeur = parPrestataire.get(prestataire);
        if (valeur == null) {
            throw new IllegalStateException("Source « " + source + " » sans entrée pour le prestataire " + prestataire);
        }
        return valeur;
    }
}

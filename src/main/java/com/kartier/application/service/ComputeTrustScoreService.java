package com.kartier.application.service;

import com.kartier.application.port.in.ComputeTrustScoreUseCase;
import com.kartier.application.port.out.LoadBilanDemandesPort;
import com.kartier.application.port.out.LoadBilanLitigesPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.trustscore.CalculTrustScore;
import com.kartier.domain.model.trustscore.DonneesTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Réunit les sources du Trust Score d'un prestataire ({@link DonneesTrustScore}, partagé avec la recherche classée,
 * #13) et délègue le calcul au domaine ({@link CalculTrustScore}).
 *
 * <ul>
 *   <li>note : évaluations reçues et déjà révélées ({@link LoadStatistiquesEvaluationsPort}) : une note encore
 *       cachée par le double aveugle (#7) n'y entre pas ;</li>
 *   <li>complétion : demandes clôturées ({@link LoadBilanDemandesPort}) ;</li>
 *   <li>vérification : le compte du prestataire ({@link LoadUserPort}) ;</li>
 *   <li>litiges (#9) : litiges tranchés et prestations dont l'issue est connue ({@link LoadBilanLitigesPort}) ; une
 *       demande terminée sans litige ne compte qu'une fois son délai de signalement écoulé
 *       ({@link Litige#DELAI_DE_SIGNALEMENT}), puisqu'un litige peut encore l'atteindre ;</li>
 *   <li>temps de réponse : aucune source. {@code updated_at} est écrasé à chaque changement de statut : la date
 *       d'acceptation d'une demande terminée est perdue (#56). Cette métrique est donc absente des mesures,
 *       c'est-à-dire indisponible : son poids est redistribué, aucune valeur n'est inventée.</li>
 * </ul>
 *
 * <p>Rien n'est stocké : quatre requêtes indexées à chaque lecture, pour un score toujours à jour. L'instant de
 * lecture vient de l'horloge injectée.
 */
@Service
@Transactional(readOnly = true)
public class ComputeTrustScoreService implements ComputeTrustScoreUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort;
    private final LoadBilanDemandesPort loadBilanDemandesPort;
    private final LoadBilanLitigesPort loadBilanLitigesPort;
    private final Clock horloge;

    public ComputeTrustScoreService(LoadUserPort loadUserPort,
                                    LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort,
                                    LoadBilanDemandesPort loadBilanDemandesPort,
                                    LoadBilanLitigesPort loadBilanLitigesPort,
                                    Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadStatistiquesEvaluationsPort = loadStatistiquesEvaluationsPort;
        this.loadBilanDemandesPort = loadBilanDemandesPort;
        this.loadBilanLitigesPort = loadBilanLitigesPort;
        this.horloge = horloge;
    }

    @Override
    public TrustScore execute(UUID prestataireId) {
        User prestataire = loadUserPort.findById(prestataireId)
            .filter(User::isPrestataire)
            .orElseThrow(() -> new PrestataireIntrouvableException(prestataireId));

        LocalDateTime maintenant = LocalDateTime.now(horloge);
        DonneesTrustScore donnees = new DonneesTrustScore(
            loadStatistiquesEvaluationsPort.loadReveleesRecuesPar(prestataireId, maintenant),
            loadBilanDemandesPort.loadPourPrestataire(prestataireId),
            prestataire.isVerifie(),
            loadBilanLitigesPort.loadPourPrestataire(prestataireId, DonneesTrustScore.clotureLitigesAuPlusTard(maintenant)));
        return CalculTrustScore.calculer(donnees.mesures());
    }
}

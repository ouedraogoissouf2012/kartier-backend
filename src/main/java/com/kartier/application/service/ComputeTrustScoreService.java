package com.kartier.application.service;

import com.kartier.application.port.in.ComputeTrustScoreUseCase;
import com.kartier.application.port.out.LoadBilanDemandesPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.trustscore.CalculTrustScore;
import com.kartier.domain.model.trustscore.Mesure;
import com.kartier.domain.model.trustscore.MetriqueTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Réunit les sources du Trust Score d'un prestataire et délègue le calcul au domaine ({@link CalculTrustScore}).
 *
 * <ul>
 *   <li>note : évaluations reçues ({@link LoadStatistiquesEvaluationsPort}) ;</li>
 *   <li>complétion : demandes clôturées ({@link LoadBilanDemandesPort}) ;</li>
 *   <li>vérification : le compte du prestataire ({@link LoadUserPort}) ;</li>
 *   <li>temps de réponse : aucune source. {@code updated_at} est écrasé à chaque changement de statut : la date
 *       d'acceptation d'une demande terminée est perdue, et l'auteur d'une annulation n'est pas enregistré ;</li>
 *   <li>litiges : aucune source avant #9.</li>
 * </ul>
 * Ces deux dernières métriques sont donc absentes des mesures, c'est-à-dire indisponibles : leur poids est
 * redistribué, aucune valeur n'est inventée.
 *
 * <p>Rien n'est stocké : trois requêtes indexées à chaque lecture, pour un score toujours à jour.
 */
@Service
@Transactional(readOnly = true)
public class ComputeTrustScoreService implements ComputeTrustScoreUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort;
    private final LoadBilanDemandesPort loadBilanDemandesPort;

    public ComputeTrustScoreService(LoadUserPort loadUserPort,
                                    LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort,
                                    LoadBilanDemandesPort loadBilanDemandesPort) {
        this.loadUserPort = loadUserPort;
        this.loadStatistiquesEvaluationsPort = loadStatistiquesEvaluationsPort;
        this.loadBilanDemandesPort = loadBilanDemandesPort;
    }

    @Override
    public TrustScore execute(UUID prestataireId) {
        User prestataire = loadUserPort.findById(prestataireId)
            .filter(User::isPrestataire)
            .orElseThrow(() -> new PrestataireIntrouvableException(prestataireId));

        Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
        mesures.put(MetriqueTrustScore.NOTE, Mesure.note(loadStatistiquesEvaluationsPort.loadRecuesPar(prestataireId)));
        mesures.put(MetriqueTrustScore.COMPLETION, Mesure.completion(loadBilanDemandesPort.loadPourPrestataire(prestataireId)));
        mesures.put(MetriqueTrustScore.VERIFICATION, Mesure.verification(prestataire.isVerifie()));
        return CalculTrustScore.calculer(mesures);
    }
}

package com.kartier.web.dto.response;

import com.kartier.domain.model.trustscore.MetriqueTrustScore;
import com.kartier.domain.model.trustscore.ResultatMetrique;
import com.kartier.domain.model.trustscore.StatutMetrique;
import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Trust Score d'un prestataire (#6).
 *
 * @param prestataireId le prestataire
 * @param statut        {@code CALCULE}, ou {@code NON_CALCULE} faute d'historique suffisant
 * @param score         de 0 à 100 ; {@code null} si non calculé
 * @param couverture    part de la formule appuyée sur des données, en % (somme des poids des métriques retenues)
 * @param metriques     les cinq métriques, dans l'ordre de la formule
 */
public record TrustScoreResponse(
    UUID prestataireId,
    StatutTrustScore statut,
    Integer score,
    int couverture,
    List<Metrique> metriques
) {

    /**
     * @param code         NOTE, COMPLETION, TEMPS_REPONSE, VERIFICATION ou LITIGES
     * @param poids        poids nominal dans la formule, en %
     * @param statut       DISPONIBLE (retenue), INSUFFISANT (trop peu d'observations) ou INDISPONIBLE (aucune source)
     * @param valeur       de 0 à 100, au dixième ; {@code null} si la métrique n'est pas disponible
     * @param observations nombre d'observations ; {@code null} si la métrique est indisponible
     */
    public record Metrique(
        MetriqueTrustScore code,
        int poids,
        StatutMetrique statut,
        BigDecimal valeur,
        Long observations
    ) {
        static Metrique from(ResultatMetrique resultat) {
            return new Metrique(
                resultat.metrique(),
                resultat.metrique().poids(),
                resultat.statut(),
                resultat.valeur(),
                resultat.observations());
        }
    }

    public static TrustScoreResponse from(UUID prestataireId, TrustScore trustScore) {
        return new TrustScoreResponse(
            prestataireId,
            trustScore.statut(),
            trustScore.score(),
            trustScore.couverture(),
            trustScore.metriques().stream().map(Metrique::from).toList());
    }
}

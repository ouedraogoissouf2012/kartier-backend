package com.kartier.domain.model.trustscore;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Les données d'un prestataire dont son Trust Score est tiré (#6). Un seul endroit décide quelle source alimente quelle
 * métrique : la lecture d'un prestataire ({@code GET /prestataires/{id}/trust-score}) et la recherche classée (#13),
 * qui lit ces données par lot, calculent donc le même score.
 *
 * @param evaluations évaluations reçues et déjà révélées (#7)
 * @param demandes    demandes clôturées
 * @param verifie     compte vérifié par un administrateur
 */
public record DonneesTrustScore(StatistiquesEvaluations evaluations, BilanDemandes demandes, boolean verifie) {

    public DonneesTrustScore {
        Objects.requireNonNull(evaluations, "evaluations");
        Objects.requireNonNull(demandes, "demandes");
    }

    /**
     * Note, complétion et vérification ; temps de réponse et litiges n'ont pas de source, ils sont donc absents,
     * c'est-à-dire indisponibles.
     */
    public Map<MetriqueTrustScore, Mesure> mesures() {
        Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
        mesures.put(MetriqueTrustScore.NOTE, Mesure.note(evaluations));
        mesures.put(MetriqueTrustScore.COMPLETION, Mesure.completion(demandes));
        mesures.put(MetriqueTrustScore.VERIFICATION, Mesure.verification(verifie));
        return mesures;
    }
}

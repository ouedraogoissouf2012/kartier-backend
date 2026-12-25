package com.kartier.domain.model.trustscore;

import com.kartier.domain.model.litige.Litige;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Les données d'un prestataire dont son Trust Score est tiré (#6, #9). Un seul endroit décide quelle source alimente
 * quelle métrique, et à quelle limite de clôture les litiges sont lus : la lecture d'un prestataire
 * ({@code GET /prestataires/{id}/trust-score}) et la recherche classée (#13), qui lit ces données par lot, calculent
 * donc le même score.
 *
 * @param evaluations évaluations reçues et déjà révélées (#7)
 * @param demandes    demandes clôturées
 * @param verifie     compte vérifié par un administrateur
 * @param litiges     prestations dont l'issue au regard des litiges est connue, et parts perdues (#9), lues à la limite
 *                    {@link #clotureLitigesAuPlusTard}
 */
public record DonneesTrustScore(StatistiquesEvaluations evaluations, BilanDemandes demandes, boolean verifie,
                                BilanLitiges litiges) {

    public DonneesTrustScore {
        Objects.requireNonNull(evaluations, "evaluations");
        Objects.requireNonNull(demandes, "demandes");
        Objects.requireNonNull(litiges, "litiges");
    }

    /**
     * Limite de clôture des demandes terminées sans litige, lues pour le bilan des litiges à l'instant {@code maintenant} :
     * une telle demande ne compte qu'une fois son délai de signalement écoulé ({@link Litige#DELAI_DE_SIGNALEMENT}),
     * puisqu'un litige peut encore l'atteindre.
     */
    public static LocalDateTime clotureLitigesAuPlusTard(LocalDateTime maintenant) {
        return maintenant.minus(Litige.DELAI_DE_SIGNALEMENT);
    }

    /**
     * Note, complétion, vérification et litiges ; le temps de réponse n'a pas de source (#56) : il est absent, c'est-à-dire
     * indisponible.
     */
    public Map<MetriqueTrustScore, Mesure> mesures() {
        Map<MetriqueTrustScore, Mesure> mesures = new EnumMap<>(MetriqueTrustScore.class);
        mesures.put(MetriqueTrustScore.NOTE, Mesure.note(evaluations));
        mesures.put(MetriqueTrustScore.COMPLETION, Mesure.completion(demandes));
        mesures.put(MetriqueTrustScore.VERIFICATION, Mesure.verification(verifie));
        mesures.put(MetriqueTrustScore.LITIGES, Mesure.litiges(litiges));
        return mesures;
    }
}

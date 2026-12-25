package com.kartier.application.port.out;

import com.kartier.domain.model.Evaluation;

import java.time.LocalDateTime;
import java.util.UUID;

/** Écriture des évaluations d'une revue en double aveugle (#7). */
public interface SaveEvaluationPort {

    /**
     * Enregistre une nouvelle évaluation telle quelle (dates comprises) et la renvoie avec son identifiant.
     *
     * @throws com.kartier.domain.exception.ConflitEvaluationException si l'évaluateur a déjà noté cette demande
     */
    Evaluation enregistrer(Evaluation evaluation);

    /**
     * Fixe la date de révélation d'une évaluation enregistrée.
     *
     * @throws IllegalStateException si l'évaluation n'existe pas
     */
    void reveler(UUID evaluationId, LocalDateTime instant);
}

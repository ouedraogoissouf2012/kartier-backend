package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.time.LocalDateTime;
import java.util.UUID;

/** Cumul des évaluations reçues par un utilisateur, lu en une seule requête d'agrégation. */
public interface LoadStatistiquesEvaluationsPort {

    /**
     * Nombre d'évaluations reçues et révélées à {@code instant} (#7), et somme de leurs notes ; 0 et 0 s'il n'y en
     * a aucune. Une note encore cachée n'entre pas dans le Trust Score.
     */
    StatistiquesEvaluations loadReveleesRecuesPar(UUID evalueId, LocalDateTime instant);
}

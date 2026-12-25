package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.util.UUID;

/** Cumul des évaluations reçues par un utilisateur, lu en une seule requête d'agrégation. */
public interface LoadStatistiquesEvaluationsPort {

    /** Nombre d'évaluations reçues et somme de leurs notes ; 0 et 0 s'il n'en a reçu aucune. */
    StatistiquesEvaluations loadRecuesPar(UUID evalueId);
}

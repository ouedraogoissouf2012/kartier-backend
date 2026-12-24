package com.kartier.application.port.in;

import com.kartier.domain.model.StatistiquesPlateforme;

/** Indicateurs globaux de la plateforme (tableau de bord d'administration). */
public interface GetStatistiquesPlateformeUseCase {
    StatistiquesPlateforme execute();
}

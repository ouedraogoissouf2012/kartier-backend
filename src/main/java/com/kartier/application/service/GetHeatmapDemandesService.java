package com.kartier.application.service;

import com.kartier.application.port.in.GetHeatmapDemandesUseCase;
import com.kartier.application.port.out.CacheHeatmapPort;
import com.kartier.application.port.out.CacheHeatmapPort.Validite;
import com.kartier.application.port.out.LoadActiviteQuartiersPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Heatmap des demandes (#15). L'administrateur est vérifié en base à chaque appel (le rôle du jeton ne suffit pas, #29),
 * avant toute lecture, même servie par le cache. Le calcul d'une période est délégué au cache : il donne l'instant du
 * calcul, qui devient la fin de la fenêtre, tronquée à la microseconde (précision des {@code TIMESTAMP}) et exprimée à
 * l'heure locale du fuseau de l'horloge injectée, comme les dates écrites par Hibernate.
 *
 * <p>Transaction en lecture seule, comme les autres lectures : un calcul (vérification de l'administrateur, relevé de
 * l'activité) lit la base dans une seule transaction.
 */
@Service
@Transactional(readOnly = true)
public class GetHeatmapDemandesService implements GetHeatmapDemandesUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadActiviteQuartiersPort loadActiviteQuartiersPort;
    private final CacheHeatmapPort cacheHeatmapPort;
    private final Clock horloge;

    public GetHeatmapDemandesService(LoadUserPort loadUserPort,
                                     LoadActiviteQuartiersPort loadActiviteQuartiersPort,
                                     CacheHeatmapPort cacheHeatmapPort,
                                     Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadActiviteQuartiersPort = loadActiviteQuartiersPort;
        this.cacheHeatmapPort = cacheHeatmapPort;
        this.horloge = horloge;
    }

    @Override
    public Heatmap execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesAnalyticsRefuseException::reserveAuxAdministrateurs);
        PeriodeHeatmap periode = query.periode();
        return cacheHeatmapPort.obtenir(periode, validite -> calculer(periode, validite));
    }

    private Heatmap calculer(PeriodeHeatmap periode, Validite validite) {
        LocalDateTime calculeLe = heureLocale(validite.calculeLe());
        LocalDateTime valableJusqua = heureLocale(validite.valableJusqua());
        return Heatmap.calculer(periode, calculeLe, valableJusqua,
            loadActiviteQuartiersPort.loadEntre(periode.debutPour(calculeLe), calculeLe));
    }

    private LocalDateTime heureLocale(Instant instant) {
        return LocalDateTime.ofInstant(instant, horloge.getZone()).truncatedTo(ChronoUnit.MICROS);
    }
}

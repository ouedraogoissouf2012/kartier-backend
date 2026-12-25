package com.kartier.application.service;

import com.kartier.application.port.in.GetRetentionCohortesUseCase;
import com.kartier.application.port.out.CacheRetentionCohortesPort;
import com.kartier.application.port.out.CacheRetentionCohortesPort.Validite;
import com.kartier.application.port.out.LoadEffectifsCohortesPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/**
 * Rétention des cohortes (#17). L'administrateur est vérifié en base à chaque appel (le rôle du jeton ne suffit pas, #29),
 * avant toute autre règle et avant le cache : un compte refusé n'apprend rien, même de la validité de sa plage, et une
 * rétention en cache n'est jamais servie à un compte désactivé.
 *
 * <p>La plage se résout sur le mois en cours de l'horloge injectée ; elle est la clé du cache, qui donne l'instant du
 * calcul. Cet instant fixe ce qui est observable ; il est exprimé à l'heure locale du fuseau de l'horloge (comme les
 * dates écrites par Hibernate), tronqué à la microseconde (précision des {@code TIMESTAMP}).
 *
 * <p>Transaction en lecture seule, comme les autres lectures : un calcul (vérification de l'administrateur, relevé des
 * effectifs) lit la base dans une seule transaction.
 */
@Service
@Transactional(readOnly = true)
public class GetRetentionCohortesService implements GetRetentionCohortesUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadEffectifsCohortesPort loadEffectifsCohortesPort;
    private final CacheRetentionCohortesPort cacheRetentionCohortesPort;
    private final Clock horloge;

    public GetRetentionCohortesService(LoadUserPort loadUserPort,
                                       LoadEffectifsCohortesPort loadEffectifsCohortesPort,
                                       CacheRetentionCohortesPort cacheRetentionCohortesPort,
                                       Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadEffectifsCohortesPort = loadEffectifsCohortesPort;
        this.cacheRetentionCohortesPort = cacheRetentionCohortesPort;
        this.horloge = horloge;
    }

    @Override
    public RetentionCohortes execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesAnalyticsRefuseException::reserveAuxAdministrateurs);
        PlageCohortes plage = PlageCohortes.resoudre(query.depuis(), query.jusqua(),
            YearMonth.from(heureLocale(horloge.instant())));
        return cacheRetentionCohortesPort.obtenir(plage, validite -> calculer(plage, validite));
    }

    private RetentionCohortes calculer(PlageCohortes plage, Validite validite) {
        return RetentionCohortes.calculer(plage, heureLocale(validite.calculeLe()), heureLocale(validite.valableJusqua()),
            loadEffectifsCohortesPort.loadInscritsEntre(plage.debut(), plage.fin()));
    }

    private LocalDateTime heureLocale(Instant instant) {
        return LocalDateTime.ofInstant(instant, horloge.getZone()).truncatedTo(ChronoUnit.MICROS);
    }
}

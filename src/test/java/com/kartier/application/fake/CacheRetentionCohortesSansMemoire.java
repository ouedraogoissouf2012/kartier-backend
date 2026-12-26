package com.kartier.application.fake;

import com.kartier.application.port.out.CacheRetentionCohortesPort;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.RetentionCohortes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Cache qui ne garde rien (substitut de {@code CacheRetentionCohortesMemoire}) : chaque appel calcule, avec pour validité
 * [instant de l'horloge, instant + durée de vie]. Il enregistre la plage demandée et la validité transmise, pour vérifier
 * que le service passe la bonne clé et construit la rétention à partir de l'instant donné par le cache. La conservation,
 * l'expiration, la capacité et la concurrence sont vérifiées par {@code CacheRetentionCohortesMemoireTest}.
 */
public class CacheRetentionCohortesSansMemoire implements CacheRetentionCohortesPort {

    /** Un appel reçu : la clé et la validité transmise au calcul. */
    public record Appel(PlageCohortes plage, Validite validite) {
    }

    private final Clock horloge;
    private final Duration dureeDeVie;
    private final List<Appel> appels = new ArrayList<>();

    public CacheRetentionCohortesSansMemoire(Clock horloge, Duration dureeDeVie) {
        this.horloge = horloge;
        this.dureeDeVie = dureeDeVie;
    }

    @Override
    public RetentionCohortes obtenir(PlageCohortes plage, Function<Validite, RetentionCohortes> calcul) {
        Instant maintenant = horloge.instant();
        Validite validite = new Validite(maintenant, maintenant.plus(dureeDeVie));
        appels.add(new Appel(plage, validite));
        return calcul.apply(validite);
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}

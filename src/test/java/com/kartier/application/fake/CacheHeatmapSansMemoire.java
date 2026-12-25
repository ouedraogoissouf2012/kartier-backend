package com.kartier.application.fake;

import com.kartier.application.port.out.CacheHeatmapPort;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Cache qui ne garde rien (substitut de {@code CacheHeatmapMemoire}) : chaque appel calcule, avec pour validité
 * [instant de l'horloge, instant + durée de vie]. Il enregistre la période demandée et la validité transmise, pour
 * vérifier que le service passe la bonne clé et construit la heatmap à partir de l'instant donné par le cache. La
 * conservation, l'expiration et la concurrence sont vérifiées par {@code CacheHeatmapMemoireTest}.
 */
public class CacheHeatmapSansMemoire implements CacheHeatmapPort {

    /** Un appel reçu : la clé et la validité transmise au calcul. */
    public record Appel(PeriodeHeatmap periode, Validite validite) {
    }

    private final Clock horloge;
    private final Duration dureeDeVie;
    private final List<Appel> appels = new ArrayList<>();

    public CacheHeatmapSansMemoire(Clock horloge, Duration dureeDeVie) {
        this.horloge = horloge;
        this.dureeDeVie = dureeDeVie;
    }

    @Override
    public Heatmap obtenir(PeriodeHeatmap periode, Function<Validite, Heatmap> calcul) {
        Instant maintenant = horloge.instant();
        Validite validite = new Validite(maintenant, maintenant.plus(dureeDeVie));
        appels.add(new Appel(periode, validite));
        return calcul.apply(validite);
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}

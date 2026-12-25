package com.kartier.infrastructure.cache;

import com.kartier.application.port.out.CacheHeatmapPort;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Cache en mémoire des heatmaps (#15), sans bibliothèque : trois entrées au plus, une par période, dont le besoin
 * (expiration sur une horloge injectée, un calcul à la fois par clé) tient en quelques lignes vérifiables. Une
 * bibliothèque de cache (Caffeine…) apporterait éviction par taille, statistiques et rafraîchissement asynchrone, dont
 * rien ne sert ici, et lirait son propre temps (un {@code Ticker}) qu'il faudrait raccorder à l'horloge.
 *
 * <ul>
 *   <li><b>Clé bornée</b> : un emplacement par valeur de {@link PeriodeHeatmap}, créé à la construction ; la table
 *       n'est jamais modifiée ensuite.</li>
 *   <li><b>Expiration</b> : une heatmap est servie tant que l'horloge injectée est dans [instant du calcul, instant +
 *       durée de vie[. Une horloge revenue avant l'instant du calcul (réglage de l'heure système) rend l'âge inconnu :
 *       la heatmap est recalculée plutôt que servie trop longtemps.</li>
 *   <li><b>Concurrence</b> : lecture sans verrou de l'entrée (champ {@code volatile}, objet immuable : jamais de
 *       données partielles) ; à défaut d'entrée valable, un verrou par période : le premier appelant calcule, les
 *       suivants l'attendent puis trouvent son résultat. Les périodes ne s'attendent pas entre elles.</li>
 *   <li><b>Erreur</b> : un calcul en erreur ne remplace rien ; l'erreur remonte à l'appelant, le suivant recalcule.</li>
 * </ul>
 *
 * <p>Durée de vie : {@code kartier.analytics.heatmap.duree-cache} (ISO-8601, une heure par défaut, de 1 s à 24 h).
 * Limite : chaque instance de l'application a son propre cache.
 */
@Component
public class CacheHeatmapMemoire implements CacheHeatmapPort {

    /** Durée de vie de l'issue (#15) : une heure, en ISO-8601 (valeur par défaut de la propriété). */
    static final String DUREE_DE_VIE_PAR_DEFAUT_ISO = "PT1H";

    public static final Duration DUREE_DE_VIE_PAR_DEFAUT = Duration.parse(DUREE_DE_VIE_PAR_DEFAUT_ISO);

    static final Duration DUREE_DE_VIE_MINIMALE = Duration.ofSeconds(1);
    static final Duration DUREE_DE_VIE_MAXIMALE = Duration.ofHours(24);

    private static final Logger LOG = LoggerFactory.getLogger(CacheHeatmapMemoire.class);

    private final Clock horloge;
    private final Duration dureeDeVie;
    private final Map<PeriodeHeatmap, Emplacement> emplacements;

    public CacheHeatmapMemoire(Clock horloge,
                               @Value("${kartier.analytics.heatmap.duree-cache:" + DUREE_DE_VIE_PAR_DEFAUT_ISO + "}") Duration dureeDeVie) {
        this.horloge = Objects.requireNonNull(horloge, "horloge");
        Objects.requireNonNull(dureeDeVie, "dureeDeVie");
        if (dureeDeVie.compareTo(DUREE_DE_VIE_MINIMALE) < 0 || dureeDeVie.compareTo(DUREE_DE_VIE_MAXIMALE) > 0) {
            throw new IllegalArgumentException("kartier.analytics.heatmap.duree-cache (KARTIER_HEATMAP_DUREE_CACHE) : "
                + "une durée de " + DUREE_DE_VIE_MINIMALE + " à " + DUREE_DE_VIE_MAXIMALE + " est attendue, reçu " + dureeDeVie);
        }
        this.dureeDeVie = dureeDeVie;
        Map<PeriodeHeatmap, Emplacement> parPeriode = new EnumMap<>(PeriodeHeatmap.class);
        for (PeriodeHeatmap periode : PeriodeHeatmap.values()) {
            parPeriode.put(periode, new Emplacement());
        }
        this.emplacements = Collections.unmodifiableMap(parPeriode);
    }

    @Override
    public Heatmap obtenir(PeriodeHeatmap periode, Function<Validite, Heatmap> calcul) {
        Emplacement emplacement = emplacements.get(Objects.requireNonNull(periode, "periode"));
        Objects.requireNonNull(calcul, "calcul");
        Entree valable = emplacement.valableA(horloge.instant());
        if (valable != null) {
            return valable.heatmap();
        }
        emplacement.verrou.lock();
        try {
            // Relu sous le verrou : un autre appelant a pu calculer pendant l'attente.
            Instant maintenant = horloge.instant();
            valable = emplacement.valableA(maintenant);
            if (valable != null) {
                return valable.heatmap();
            }
            Validite validite = new Validite(maintenant, maintenant.plus(dureeDeVie));
            long debut = System.nanoTime();
            Heatmap heatmap = Objects.requireNonNull(calcul.apply(validite), "calcul sans résultat");
            if (heatmap.periode() != periode) {
                throw new IllegalStateException("Heatmap " + heatmap.periode().code() + " calculée pour la clé " + periode.code());
            }
            emplacement.entree = new Entree(heatmap, validite);
            LOG.info("Heatmap {} calculée en {} ms : {} quartier(s), servie jusqu'à {}", periode.code(),
                (System.nanoTime() - debut) / 1_000_000, heatmap.quartiers().size(), heatmap.valableJusqua());
            return heatmap;
        } finally {
            emplacement.verrou.unlock();
        }
    }

    /** Emplacement d'une période : la dernière heatmap calculée et le verrou de son calcul. */
    private static final class Emplacement {

        private final ReentrantLock verrou = new ReentrantLock();
        private volatile Entree entree;

        /** L'entrée si {@code instant} est dans sa validité, sinon {@code null}. */
        Entree valableA(Instant instant) {
            Entree courante = entree;
            return courante != null && courante.validite().contient(instant) ? courante : null;
        }
    }

    private record Entree(Heatmap heatmap, Validite validite) {
    }
}

package com.kartier.infrastructure.cache;

import com.kartier.application.port.out.CacheRetentionCohortesPort;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Cache en mémoire de la rétention des cohortes (#17), sans bibliothèque, comme celui de la heatmap (ADR 0004) :
 *
 * <ul>
 *   <li><b>Clé</b> : la plage de mois. Les plages possibles sont nombreuses (toute paire de mois de 2000 à aujourd'hui,
 *       24 mois au plus) : <b>{@value #CAPACITE} entrées au plus</b>, la moins récemment lue part la première. Un écran
 *       d'administration n'en lit que quelques-unes (les 12 derniers mois, quelques périodes choisies).</li>
 *   <li><b>Expiration</b> : une rétention est servie tant que l'horloge injectée est dans [instant du calcul, instant +
 *       durée de vie[. Une horloge revenue avant l'instant du calcul (réglage de l'heure système) rend l'âge inconnu : la
 *       rétention est recalculée.</li>
 *   <li><b>Un calcul à la fois</b> par instance, quelle que soit la plage : chaque calcul lit tous les inscrits de sa
 *       plage et leurs interactions (plusieurs secondes sur un gros volume, ADR 0006) ; des administrateurs qui lisent
 *       en même temps des plages différentes n'en lancent pas plusieurs en parallèle sur la base. Les appelants d'une
 *       même plage attendent le calcul en cours et reçoivent son résultat ; une entrée valable est servie sans attendre
 *       (lecture sous un verrou bref, jamais pendant un calcul).</li>
 *   <li><b>Erreur</b> : un calcul en erreur ne remplace rien ; l'erreur remonte à l'appelant, le suivant recalcule. Une
 *       rétention expirée n'est jamais resservie.</li>
 * </ul>
 *
 * <p>Durée de vie : {@code kartier.analytics.cohortes.duree-cache} (ISO-8601, une heure par défaut, de 1 s à 24 h).
 * Limite : chaque instance de l'application a son propre cache.
 */
@Component
public class CacheRetentionCohortesMemoire implements CacheRetentionCohortesPort {

    /** Nombre maximal de plages gardées. */
    public static final int CAPACITE = 16;

    /** Durée de vie par défaut, en ISO-8601 (valeur par défaut de la propriété) : une heure, comme la heatmap. */
    static final String DUREE_DE_VIE_PAR_DEFAUT_ISO = "PT1H";

    public static final Duration DUREE_DE_VIE_PAR_DEFAUT = Duration.parse(DUREE_DE_VIE_PAR_DEFAUT_ISO);

    static final Duration DUREE_DE_VIE_MINIMALE = Duration.ofSeconds(1);
    static final Duration DUREE_DE_VIE_MAXIMALE = Duration.ofHours(24);

    private static final Logger LOG = LoggerFactory.getLogger(CacheRetentionCohortesMemoire.class);

    private final Clock horloge;
    private final Duration dureeDeVie;
    /** Ordre d'accès : la première entrée est la moins récemment lue. Gardée par son propre moniteur. */
    private final Map<PlageCohortes, Entree> entrees = new LinkedHashMap<>(CAPACITE * 2, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<PlageCohortes, Entree> plusAncienne) {
            return size() > CAPACITE;
        }
    };
    private final ReentrantLock calculEnCours = new ReentrantLock();

    public CacheRetentionCohortesMemoire(Clock horloge,
                                         @Value("${kartier.analytics.cohortes.duree-cache:" + DUREE_DE_VIE_PAR_DEFAUT_ISO + "}")
                                         Duration dureeDeVie) {
        this.horloge = Objects.requireNonNull(horloge, "horloge");
        Objects.requireNonNull(dureeDeVie, "dureeDeVie");
        if (dureeDeVie.compareTo(DUREE_DE_VIE_MINIMALE) < 0 || dureeDeVie.compareTo(DUREE_DE_VIE_MAXIMALE) > 0) {
            throw new IllegalArgumentException("kartier.analytics.cohortes.duree-cache (KARTIER_COHORTES_DUREE_CACHE) : "
                + "une durée de " + DUREE_DE_VIE_MINIMALE + " à " + DUREE_DE_VIE_MAXIMALE + " est attendue, reçu " + dureeDeVie);
        }
        this.dureeDeVie = dureeDeVie;
    }

    @Override
    public RetentionCohortes obtenir(PlageCohortes plage, Function<Validite, RetentionCohortes> calcul) {
        Objects.requireNonNull(plage, "plage");
        Objects.requireNonNull(calcul, "calcul");
        RetentionCohortes valable = valableA(plage, horloge.instant());
        if (valable != null) {
            return valable;
        }
        calculEnCours.lock();
        try {
            // Relu sous le verrou : un autre appelant a pu calculer cette plage pendant l'attente.
            Instant maintenant = horloge.instant();
            valable = valableA(plage, maintenant);
            if (valable != null) {
                return valable;
            }
            Validite validite = new Validite(maintenant, maintenant.plus(dureeDeVie));
            long debut = System.nanoTime();
            RetentionCohortes retention = Objects.requireNonNull(calcul.apply(validite), "calcul sans résultat");
            if (!retention.plage().equals(plage)) {
                throw new IllegalStateException("Rétention de " + retention.plage() + " calculée pour la clé " + plage);
            }
            synchronized (entrees) {
                entrees.put(plage, new Entree(retention, validite));
            }
            LOG.info("Rétention des cohortes {} à {} calculée en {} ms, servie jusqu'à {}", plage.depuis(), plage.jusqua(),
                (System.nanoTime() - debut) / 1_000_000, retention.valableJusqua());
            return retention;
        } finally {
            calculEnCours.unlock();
        }
    }

    /** La rétention en cache de {@code plage} si {@code instant} est dans sa validité ; sinon {@code null}, entrée expirée retirée. */
    private RetentionCohortes valableA(PlageCohortes plage, Instant instant) {
        synchronized (entrees) {
            Entree entree = entrees.get(plage);
            if (entree == null) {
                return null;
            }
            if (entree.validite().contient(instant)) {
                return entree.retention();
            }
            entrees.remove(plage);
            return null;
        }
    }

    private record Entree(RetentionCohortes retention, Validite validite) {
    }
}

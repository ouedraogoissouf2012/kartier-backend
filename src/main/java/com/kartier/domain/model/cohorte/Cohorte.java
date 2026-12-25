package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Cohorte d'un mois d'inscription (#17) : ses clients, ses prestataires, et l'ensemble des deux. Le taux de l'ensemble est
 * celui de la somme des effectifs (actifs des deux rôles sur inscrits des deux rôles), pas la moyenne des taux des
 * segments.
 *
 * @param mois         mois d'inscription
 * @param ensemble     clients et prestataires ensemble
 * @param clients      les inscrits {@code CLIENT}
 * @param prestataires les inscrits {@code PRESTATAIRE}
 */
public record Cohorte(YearMonth mois, SegmentCohorte ensemble, SegmentCohorte clients, SegmentCohorte prestataires) {

    public Cohorte {
        Objects.requireNonNull(mois, "mois");
        Objects.requireNonNull(ensemble, "ensemble");
        Objects.requireNonNull(clients, "clients");
        Objects.requireNonNull(prestataires, "prestataires");
        if (ensemble.inscrits() != Math.addExact(clients.inscrits(), prestataires.inscrits())) {
            throw new IllegalArgumentException("Inscrits de l'ensemble (" + ensemble.inscrits() + ") différents de la somme des segments");
        }
        if (!ensemble.estDuMois(mois) || !clients.estDuMois(mois) || !prestataires.estDuMois(mois)) {
            throw new IllegalArgumentException("Segment d'un autre mois que " + mois);
        }
    }

    /** La cohorte vue à l'instant {@code calculeLe}, à partir des effectifs relevés de ses clients et de ses prestataires. */
    public static Cohorte mesurer(LocalDateTime calculeLe, EffectifsCohorte clients, EffectifsCohorte prestataires) {
        Objects.requireNonNull(clients, "clients");
        Objects.requireNonNull(prestataires, "prestataires");
        if (clients.role() != UserRole.CLIENT || prestataires.role() != UserRole.PRESTATAIRE) {
            throw new IllegalArgumentException("Effectifs attendus : clients puis prestataires, reçus "
                + clients.role() + " et " + prestataires.role());
        }
        YearMonth mois = clients.mois();
        if (!mois.equals(prestataires.mois())) {
            throw new IllegalArgumentException("Effectifs de deux mois : " + mois + " et " + prestataires.mois());
        }
        Map<JalonRetention, Long> actifsEnsemble = new EnumMap<>(JalonRetention.class);
        for (JalonRetention jalon : JalonRetention.values()) {
            actifsEnsemble.put(jalon, Math.addExact(clients.actifs(jalon), prestataires.actifs(jalon)));
        }
        long inscritsEnsemble = Math.addExact(clients.inscrits(), prestataires.inscrits());
        return new Cohorte(mois,
            SegmentCohorte.mesurer(mois, calculeLe, inscritsEnsemble, actifsEnsemble),
            SegmentCohorte.mesurer(mois, calculeLe, clients.inscrits(), clients.actifs()),
            SegmentCohorte.mesurer(mois, calculeLe, prestataires.inscrits(), prestataires.actifs()));
    }
}

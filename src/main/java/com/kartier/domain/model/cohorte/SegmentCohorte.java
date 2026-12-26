package com.kartier.domain.model.cohorte;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Segment d'une cohorte (#17) : l'ensemble des inscrits du mois, ses clients ou ses prestataires. Ses inscrits, et une
 * rétention par jalon, dans l'ordre J30, J60, J90.
 *
 * @param inscrits  inscrits du segment
 * @param retention une rétention par jalon, dans l'ordre de {@link JalonRetention}
 */
public record SegmentCohorte(long inscrits, List<Retention> retention) {

    public SegmentCohorte {
        if (inscrits < 0) {
            throw new IllegalArgumentException("Inscrits négatifs : " + inscrits);
        }
        retention = List.copyOf(Objects.requireNonNull(retention, "retention"));
        JalonRetention[] jalons = JalonRetention.values();
        if (retention.size() != jalons.length) {
            throw new IllegalArgumentException("Une rétention par jalon attendue : " + retention.size());
        }
        for (int i = 0; i < jalons.length; i++) {
            Retention mesure = retention.get(i);
            if (mesure.jalon() != jalons[i]) {
                throw new IllegalArgumentException("Rétention " + mesure.jalon() + " à la place de " + jalons[i]);
            }
            exigerCoherente(mesure, inscrits);
        }
    }

    /**
     * Segment de la cohorte {@code mois} vu à l'instant {@code calculeLe}.
     *
     * @param actifs pour chaque jalon, les inscrits actifs dans sa fenêtre
     */
    public static SegmentCohorte mesurer(YearMonth mois, LocalDateTime calculeLe, long inscrits, Map<JalonRetention, Long> actifs) {
        Objects.requireNonNull(actifs, "actifs");
        List<Retention> mesures = new ArrayList<>();
        for (JalonRetention jalon : JalonRetention.values()) {
            Long nombre = actifs.get(jalon);
            if (nombre == null) {
                throw new IllegalArgumentException("Actifs du jalon " + jalon + " manquants");
            }
            mesures.add(Retention.mesurer(jalon, mois, calculeLe, inscrits, nombre));
        }
        return new SegmentCohorte(inscrits, mesures);
    }

    /** La rétention à {@code jalon}. */
    public Retention retention(JalonRetention jalon) {
        return retention.get(Objects.requireNonNull(jalon, "jalon").ordinal());
    }

    /** Vrai si chaque rétention porte la date d'observation de son jalon pour la cohorte {@code mois}. */
    public boolean estDuMois(YearMonth mois) {
        return retention.stream().allMatch(mesure -> mesure.observableLe().equals(mesure.jalon().observableLe(mois)));
    }

    private static void exigerCoherente(Retention mesure, long inscrits) {
        switch (mesure.statut()) {
            case MESUREE -> {
                if (inscrits == 0 || mesure.actifs() > inscrits
                    || !mesure.taux().equals(Retention.taux(mesure.actifs(), inscrits))) {
                    throw new IllegalArgumentException("Rétention " + mesure.jalon() + " incohérente avec " + inscrits
                        + " inscrits : " + mesure.actifs() + " actifs, " + mesure.taux() + " %");
                }
            }
            case SANS_INSCRIT -> {
                if (inscrits != 0) {
                    throw new IllegalArgumentException("Rétention " + mesure.jalon() + " sans inscrit pour " + inscrits + " inscrits");
                }
            }
            case EN_COURS -> {
                // Rien de publié : rien à rapprocher des inscrits.
            }
        }
    }
}

package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;

import java.time.YearMonth;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Effectifs relevés d'une cohorte pour un rôle (#17) : les {@code inscrits} du mois {@code mois} qui ont ce rôle, et pour
 * chaque jalon le nombre d'entre eux actifs dans sa fenêtre ({@link JalonRetention}). Donnée brute du relevé
 * ({@code LoadEffectifsCohortesPort}) : les actifs d'un jalon pas encore observable y figurent, ils ne sont jamais publiés.
 *
 * <p>Seuls les rôles ouverts à l'inscription forment des cohortes : un administrateur est nommé, il n'est pas un
 * utilisateur de la place de marché.
 *
 * @param mois     mois d'inscription
 * @param role     {@code CLIENT} ou {@code PRESTATAIRE}
 * @param inscrits inscrits du mois avec ce rôle
 * @param actifs   pour chaque jalon, les inscrits actifs dans sa fenêtre (entre 0 et {@code inscrits})
 */
public record EffectifsCohorte(YearMonth mois, UserRole role, long inscrits, Map<JalonRetention, Long> actifs) {

    public EffectifsCohorte {
        Objects.requireNonNull(mois, "mois");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(actifs, "actifs");
        if (!role.estOuvertALInscription()) {
            throw new IllegalArgumentException("Aucune cohorte pour le rôle " + role);
        }
        if (inscrits < 0) {
            throw new IllegalArgumentException("Inscrits négatifs : " + inscrits);
        }
        Map<JalonRetention, Long> copie = new EnumMap<>(JalonRetention.class);
        for (JalonRetention jalon : JalonRetention.values()) {
            if (!actifs.containsKey(jalon)) {
                throw new IllegalArgumentException("Actifs du jalon " + jalon + " manquants");
            }
            long nombre = Objects.requireNonNull(actifs.get(jalon), "actifs " + jalon);
            if (nombre < 0 || nombre > inscrits) {
                throw new IllegalArgumentException("Actifs " + jalon + " hors de [0, " + inscrits + "] : " + nombre);
            }
            copie.put(jalon, nombre);
        }
        actifs = Collections.unmodifiableMap(copie);
    }

    /** Une cohorte sans inscrit pour ce mois et ce rôle. */
    public static EffectifsCohorte aucun(YearMonth mois, UserRole role) {
        Map<JalonRetention, Long> zero = new EnumMap<>(JalonRetention.class);
        for (JalonRetention jalon : JalonRetention.values()) {
            zero.put(jalon, 0L);
        }
        return new EffectifsCohorte(mois, role, 0, zero);
    }

    /** Inscrits actifs dans la fenêtre de {@code jalon}. */
    public long actifs(JalonRetention jalon) {
        return actifs.get(Objects.requireNonNull(jalon, "jalon"));
    }
}

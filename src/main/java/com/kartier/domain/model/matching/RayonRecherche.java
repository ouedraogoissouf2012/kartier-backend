package com.kartier.domain.model.matching;

import com.kartier.domain.exception.RayonRechercheInvalideException;

/**
 * Rayon d'une recherche de services, en kilomètres (#13) : il borne la zone des candidats et normalise leur distance
 * (un prestataire au bord du rayon a une métrique de distance nulle). Toujours fini et strictement positif.
 *
 * @param km le rayon effectif
 */
public record RayonRecherche(double km) {

    /** Rayon d'une recherche qui n'en précise pas de positif (comportement antérieur à #13, conservé). */
    public static final double PAR_DEFAUT_KM = 5.0;

    public RayonRecherche {
        if (!(Double.isFinite(km) && km > 0)) {
            throw new RayonRechercheInvalideException(
                "Rayon de recherche invalide : un nombre fini et strictement positif de kilomètres est attendu");
        }
    }

    /**
     * Rayon effectif d'une recherche : celui demandé s'il est positif, {@value #PAR_DEFAUT_KM} km s'il est nul ou
     * négatif.
     *
     * @throws RayonRechercheInvalideException si la valeur n'est pas finie
     */
    public static RayonRecherche demande(double km) {
        if (!Double.isFinite(km)) {
            throw new RayonRechercheInvalideException("Rayon de recherche invalide : un nombre fini de kilomètres est attendu");
        }
        return new RayonRecherche(km > 0 ? km : PAR_DEFAUT_KM);
    }
}

package com.kartier.domain.model.matching;

import com.kartier.domain.exception.RayonRechercheInvalideException;

/**
 * Rayon d'une recherche de services, en kilomètres (#13) : il borne la zone des candidats et normalise leur distance
 * (un prestataire au bord du rayon a une métrique de distance nulle). Toujours supérieur à 0 et d'au plus
 * {@value #MAX_KM} km (#33, ADR 0014) : une autre valeur est refusée, jamais remplacée.
 *
 * @param km le rayon effectif
 */
public record RayonRecherche(double km) {

    /** Rayon d'une recherche qui n'en précise pas (paramètre absent ou vide de {@code GET /services/search}). */
    public static final double PAR_DEFAUT_KM = 5.0;

    /**
     * Une recherche « de proximité » : 50 km couvrent l'agglomération d'Abidjan d'un bout à l'autre (environ 41 km à vol
     * d'oiseau entre les centres de Songon et de Bingerville). Au-delà, le service n'est plus de proximité et la distance,
     * normalisée par le rayon, ne départage plus les prestataires (35 % du score). Le coût d'une recherche est borné à
     * part : 500 candidats notés au plus, 50 résultats rendus.
     */
    public static final double MAX_KM = 50.0;

    /** @throws RayonRechercheInvalideException si le rayon est nul, négatif, au-delà de {@value #MAX_KM} km, ou non fini */
    public RayonRecherche {
        // !(x > 0 && x <= max) : NaN échoue à toute comparaison et est refusé avec le reste.
        if (!(km > 0 && km <= MAX_KM)) {
            throw new RayonRechercheInvalideException(
                "Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu");
        }
    }
}

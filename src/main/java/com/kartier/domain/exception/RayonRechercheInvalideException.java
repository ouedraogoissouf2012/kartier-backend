package com.kartier.domain.exception;

/**
 * Rayon de recherche inutilisable : valeur non finie (NaN, infini), qui ne borne aucune zone et ne peut normaliser
 * aucune distance (#13). Traduite en 400. Le message ne renvoie jamais la valeur reçue.
 */
public class RayonRechercheInvalideException extends RuntimeException {
    public RayonRechercheInvalideException(String message) {
        super(message);
    }
}

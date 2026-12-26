package com.kartier.domain.exception;

/**
 * Coordonnées GPS qui ne désignent aucun point de la Terre : latitude hors de [-90, 90], longitude hors de
 * [-180, 180], ou valeur non finie (#11). Traduite en 400. Le message ne renvoie jamais la valeur reçue.
 */
public class CoordonneesInvalidesException extends SaisieInvalideException {
    public CoordonneesInvalidesException(String message) {
        super(CodeRefus.COORDONNEES_INVALIDES, message);
    }
}

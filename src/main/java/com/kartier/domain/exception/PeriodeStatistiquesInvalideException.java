package com.kartier.domain.exception;

/**
 * Période des statistiques d'un prestataire hors de l'ensemble accepté (#27). Traduite en 400. Le message liste les valeurs
 * acceptées et ne renvoie jamais la valeur reçue.
 */
public class PeriodeStatistiquesInvalideException extends SaisieInvalideException {
    public PeriodeStatistiquesInvalideException(String codesAcceptes) {
        super(CodeRefus.PERIODE_INVALIDE, "Période invalide : valeurs acceptées " + codesAcceptes);
    }
}

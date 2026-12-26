package com.kartier.domain.exception;

/**
 * Période des statistiques d'un prestataire hors de l'ensemble accepté (#27). Traduite en 400. Le message liste les valeurs
 * acceptées et ne renvoie jamais la valeur reçue.
 */
public class PeriodeStatistiquesInvalideException extends RuntimeException {
    public PeriodeStatistiquesInvalideException(String codesAcceptes) {
        super("Période invalide : valeurs acceptées " + codesAcceptes);
    }
}

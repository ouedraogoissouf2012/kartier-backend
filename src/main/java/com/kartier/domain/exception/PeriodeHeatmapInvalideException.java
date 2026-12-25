package com.kartier.domain.exception;

/**
 * Période de la heatmap hors de l'ensemble accepté (#15). Traduite en 400. Le message liste les valeurs acceptées et
 * ne renvoie jamais la valeur reçue.
 */
public class PeriodeHeatmapInvalideException extends RuntimeException {
    public PeriodeHeatmapInvalideException(String codesAcceptes) {
        super("Période invalide : valeurs acceptées " + codesAcceptes);
    }
}

package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;

/** La machine d'états d'une demande ne permet pas de passer de {@code depart} à {@code cible} (#21). */
public class TransitionStatutInvalideException extends RuntimeException {
    public TransitionStatutInvalideException(StatutDemande depart, StatutDemande cible) {
        super("Une demande ne peut pas passer de " + depart + " à " + cible);
    }
}

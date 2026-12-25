package com.kartier.application.port.in;

import com.kartier.domain.model.VueRevue;

import java.util.UUID;

/**
 * Un participant d'une demande terminée note l'autre participant, en double aveugle (#7, #25). L'évalué n'est
 * jamais choisi par l'appelant : c'est l'autre participant de la demande.
 */
public interface SubmitEvaluationUseCase {

    /** {@code evaluateurId} : l'utilisateur authentifié. */
    record Command(
        UUID demandeId,
        UUID evaluateurId,
        int note,
        String commentaire
    ) {}

    /** La revue de la demande vue par l'évaluateur, après sa note. */
    VueRevue execute(Command command);
}

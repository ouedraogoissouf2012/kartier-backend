package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Revue d'une demande telle qu'un participant a le droit de la voir (#7) : sa propre note, toujours ; celle de
 * l'autre partie, seulement une fois révélée.
 *
 * @param demandeId  la demande
 * @param role       rôle du lecteur dans la demande
 * @param statut     état de la revue pour ce lecteur
 * @param echeance   fin du délai d'évaluation ; absente si la demande n'est pas terminée
 * @param noteDonnee la note du lecteur, s'il a noté
 * @param noteRecue  la note de l'autre partie, seulement si elle est révélée au lecteur
 */
public record VueRevue(
    UUID demandeId,
    ParticipantDemande role,
    StatutRevue statut,
    LocalDateTime echeance,
    Evaluation noteDonnee,
    Evaluation noteRecue
) {}

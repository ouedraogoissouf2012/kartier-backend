package com.kartier.domain.model;

/**
 * État de la revue d'une demande, du point de vue d'un participant (#7). Il ne dit jamais si l'autre partie a
 * noté tant que sa note n'est pas révélée : {@link #A_NOTER} vaut que l'autre ait noté ou non.
 */
public enum StatutRevue {
    /** La demande n'est pas terminée, ou n'a plus d'autre participant : rien à noter. */
    NON_EVALUABLE,
    /** Le participant n'a pas noté, l'échéance n'est pas atteinte. */
    A_NOTER,
    /** Le participant a noté ; l'autre partie n'a pas encore noté, l'échéance n'est pas atteinte. */
    EN_ATTENTE,
    /** La note de l'autre partie est révélée au participant. */
    REVELEE,
    /** L'échéance est passée sans note de l'autre partie. */
    CLOSE
}

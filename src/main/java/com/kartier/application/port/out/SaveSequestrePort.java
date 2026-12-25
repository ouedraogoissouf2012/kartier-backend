package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.model.sequestre.Sequestre;

/**
 * Écritures des séquestres (#5), à appeler dans la transaction du use case. Elles détectent les modifications
 * concurrentes au lieu de les écraser : la base, et non une lecture antérieure, a le dernier mot.
 */
public interface SaveSequestrePort {

    /**
     * Enregistre un nouveau séquestre (sans identifiant) et le renvoie avec son identifiant.
     *
     * @throws ConflitSequestreException ({@code SEQUESTRE_EXISTANT}) si la demande ou le devis a déjà un séquestre
     */
    Sequestre ouvrir(Sequestre nouveau);

    /**
     * Enregistre la transition {@code avant → apres} d'un même séquestre, à condition qu'il soit encore, en base, au
     * statut et au règlement de {@code avant}. Les colonnes figées à l'ouverture ne sont pas réécrites.
     *
     * @throws ConflitSequestreException ({@code MODIFICATION_CONCURRENTE}) si le séquestre a changé entre-temps ;
     *                                   ({@code ENCAISSEMENT_EN_DOUBLE}) si la référence d'encaissement sert déjà à un
     *                                   autre séquestre
     */
    Sequestre enregistrer(Sequestre avant, Sequestre apres);
}

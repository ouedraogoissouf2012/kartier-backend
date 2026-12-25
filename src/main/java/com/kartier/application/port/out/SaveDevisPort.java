package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.Devis;

/**
 * Écritures des devis, à appeler dans la transaction du use case. Les deux méthodes détectent les modifications
 * concurrentes au lieu de les écraser : la base, et non une lecture antérieure, a le dernier mot.
 */
public interface SaveDevisPort {

    /**
     * Enregistre un nouveau devis (sans identifiant) et le renvoie avec son identifiant.
     *
     * @throws ConflitDevisException si la demande a déjà un devis actif (enregistré entre-temps par une autre requête)
     */
    Devis ajouter(Devis devis);

    /**
     * Enregistre la clôture d'un devis (statut et date de clôture), à condition qu'il soit encore {@code PROPOSE}
     * en base.
     *
     * @throws ConflitDevisException si le devis n'existe pas ou n'est plus en attente (clos entre-temps)
     */
    Devis cloturer(Devis devis);
}

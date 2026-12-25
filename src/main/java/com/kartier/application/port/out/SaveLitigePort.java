package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.model.litige.Litige;

/**
 * Écritures des litiges (#9), dans la transaction du use case. La base, et non une lecture antérieure, a le dernier
 * mot : une écriture concurrente est détectée, jamais écrasée.
 */
public interface SaveLitigePort {

    /**
     * Enregistre un nouveau litige (sans identifiant) et le renvoie avec son identifiant.
     *
     * @throws ConflitLitigeException ({@code MODIFICATION_CONCURRENTE}) si la base refuse un second litige non retiré
     *                                sur la demande, ou un second litige du même auteur
     */
    Litige ajouter(Litige litige);

    /**
     * Enregistre la transition {@code avant → apres} d'un même litige, à condition qu'il soit encore au statut de
     * {@code avant} en base.
     *
     * @return {@code apres}
     * @throws ConflitLitigeException ({@code MODIFICATION_CONCURRENTE}) si une autre requête l'a modifié entre-temps
     */
    Litige enregistrer(Litige avant, Litige apres);
}

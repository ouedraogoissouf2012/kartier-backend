package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.BilanLitiges;

import java.time.LocalDateTime;
import java.util.UUID;

/** Litiges d'un prestataire pour le Trust Score (#9), comptés en une seule requête d'agrégation. */
public interface LoadBilanLitigesPort {

    /**
     * Prestations du prestataire dont l'issue est connue, et pertes en centièmes de litige (définitions :
     * {@link BilanLitiges}).
     *
     * @param clotureAuPlusTard une demande terminée sans litige ne compte que si elle a été close à cet instant ou
     *                          avant (son délai de signalement est alors écoulé)
     */
    BilanLitiges loadPourPrestataire(UUID prestataireId, LocalDateTime clotureAuPlusTard);
}

package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.BilanLitiges;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Litiges de plusieurs prestataires pour leur Trust Score, comptés en une seule requête d'agrégation, quel que soit leur
 * nombre (recherche classée, #13). Même règle que {@link LoadBilanLitigesPort} pour un seul.
 */
public interface LoadBilanLitigesParLotPort {

    /**
     * Pour chaque prestataire demandé, et pour lui seul : ses prestations dont l'issue est connue et ses pertes en
     * centièmes de litige (définitions : {@link BilanLitiges}). Une entrée par identifiant demandé : 0 et 0 pour qui n'a
     * aucune prestation dont l'issue est connue.
     *
     * @param clotureAuPlusTard une demande terminée sans litige ne compte que si elle a été close à cet instant ou avant
     */
    Map<UUID, BilanLitiges> loadPourPrestataires(Set<UUID> prestataireIds, LocalDateTime clotureAuPlusTard);
}

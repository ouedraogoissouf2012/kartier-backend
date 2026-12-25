package com.kartier.application.port.out;

import com.kartier.domain.model.matching.CriteresMatching;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Historique entre un client et plusieurs prestataires, compté en une seule requête d'agrégation, quel que soit leur
 * nombre (recherche classée, #13).
 */
public interface LoadCollaborationsPort {

    /**
     * Pour chaque prestataire demandé : ses collaborations réussies avec ce client, c'est-à-dire leurs demandes
     * TERMINEE que ce client n'a pas notées sous {@link CriteresMatching#NOTE_SATISFAISANTE_MIN}. La note est celle du
     * client lui-même : elle compte dès qu'il l'a donnée, révélée ou non (le double aveugle protège l'autre partie,
     * pas l'auteur de sa propre note). Une entrée par identifiant demandé : 0 sans collaboration.
     */
    Map<UUID, Long> compterReussies(UUID clientId, Set<UUID> prestataireIds);
}

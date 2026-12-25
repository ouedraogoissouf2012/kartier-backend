package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadCollaborationsPort;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.CriteresMatching;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParPrestataire;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Collaborations réussies d'un client avec plusieurs prestataires (#13) : un comptage groupé, en une requête, quel que
 * soit leur nombre. La règle (demande TERMINEE, note du client d'au moins {@link CriteresMatching#NOTE_SATISFAISANTE_MIN})
 * vient du domaine et est passée en paramètre.
 */
@Component
@RequiredArgsConstructor
public class CollaborationsPersistenceAdapter implements LoadCollaborationsPort {

    private final DemandeJpaRepository demandeJpaRepository;

    @Override
    public Map<UUID, Long> compterReussies(UUID clientId, Set<UUID> prestataireIds) {
        if (prestataireIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Long> lues = new HashMap<>();
        for (NombreParPrestataire ligne : demandeJpaRepository.compterCollaborationsReussies(
            clientId, prestataireIds, StatutDemande.TERMINEE, (short) CriteresMatching.NOTE_SATISFAISANTE_MIN)) {
            lues.put(ligne.getPrestataireId(), ligne.getNombre());
        }
        Map<UUID, Long> parPrestataire = new LinkedHashMap<>();
        for (UUID prestataire : prestataireIds) {
            parPrestataire.put(prestataire, lues.getOrDefault(prestataire, 0L));
        }
        return parPrestataire;
    }
}

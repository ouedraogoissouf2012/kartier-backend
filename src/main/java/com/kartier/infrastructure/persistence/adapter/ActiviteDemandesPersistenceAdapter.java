package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadActiviteDemandesPort;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.ActiviteDemandes;
import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParPrestataireEtStatut;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Activité de plusieurs prestataires (#13) : un comptage groupé par prestataire et par statut, en une requête, quel
 * que soit leur nombre. Un prestataire sans ligne n'a aucune demande.
 */
@Component
@RequiredArgsConstructor
public class ActiviteDemandesPersistenceAdapter implements LoadActiviteDemandesPort {

    private final DemandeJpaRepository demandeJpaRepository;

    @Override
    public Map<UUID, ActiviteDemandes> loadPourPrestataires(Set<UUID> prestataireIds) {
        if (prestataireIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<StatutDemande, Long>> compteurs = new HashMap<>();
        for (NombreParPrestataireEtStatut ligne : demandeJpaRepository.compterParStatutPourPrestataires(prestataireIds)) {
            compteurs.computeIfAbsent(ligne.getPrestataireId(), id -> new EnumMap<>(StatutDemande.class))
                .put(ligne.getStatut(), ligne.getNombre());
        }
        Map<UUID, ActiviteDemandes> parPrestataire = new LinkedHashMap<>();
        for (UUID prestataire : prestataireIds) {
            Map<StatutDemande, Long> siens = compteurs.getOrDefault(prestataire, Map.of());
            parPrestataire.put(prestataire, new ActiviteDemandes(
                new BilanDemandes(siens.getOrDefault(StatutDemande.TERMINEE, 0L), siens.getOrDefault(StatutDemande.ANNULEE, 0L)),
                siens.getOrDefault(StatutDemande.EN_COURS, 0L)));
        }
        return parPrestataire;
    }
}

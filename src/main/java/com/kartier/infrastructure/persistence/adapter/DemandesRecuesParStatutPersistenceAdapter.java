package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadDemandesRecuesParStatutPort;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Relevé des demandes reçues par un prestataire (#27) : une requête d'agrégation
 * ({@link DemandeJpaRepository#compterRecuesParStatut}), typée sur les statuts du domaine, sans charger aucune entité.
 */
@Component
@RequiredArgsConstructor
public class DemandesRecuesParStatutPersistenceAdapter implements LoadDemandesRecuesParStatutPort {

    private final DemandeJpaRepository demandeJpaRepository;

    @Override
    public List<DemandesParStatut> loadPourPrestataire(UUID prestataireId, FenetreStatistiques fenetre) {
        return demandeJpaRepository.compterRecuesParStatut(prestataireId, fenetre.debut(), fenetre.fin(), StatutDevis.ACCEPTE)
            .stream()
            .map(ligne -> new DemandesParStatut(ligne.getStatut(), ligne.getNombre(), ligne.getMontantDevisAcceptesXof()))
            .toList();
    }
}

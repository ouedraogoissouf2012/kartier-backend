package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadBilanDemandesPort;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParStatut;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Bilan des demandes clôturées d'un prestataire : un comptage groupé par statut, en une requête. */
@Component
@RequiredArgsConstructor
public class BilanDemandesPersistenceAdapter implements LoadBilanDemandesPort {

    private final DemandeJpaRepository demandeJpaRepository;

    @Override
    public BilanDemandes loadPourPrestataire(UUID prestataireId) {
        Map<StatutDemande, Long> parStatut = new EnumMap<>(StatutDemande.class);
        for (NombreParStatut ligne : demandeJpaRepository.compterParStatutPourPrestataire(prestataireId)) {
            parStatut.put(ligne.getStatut(), ligne.getNombre());
        }
        return new BilanDemandes(
            parStatut.getOrDefault(StatutDemande.TERMINEE, 0L),
            parStatut.getOrDefault(StatutDemande.ANNULEE, 0L));
    }
}

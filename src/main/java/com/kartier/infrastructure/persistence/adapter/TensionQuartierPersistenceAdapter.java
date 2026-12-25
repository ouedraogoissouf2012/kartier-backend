package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadTensionQuartierPort;
import com.kartier.domain.model.surge.TensionQuartier;
import com.kartier.infrastructure.persistence.repository.TensionQuartierJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/** Tension d'un quartier (surge pricing, #14) : une requête d'agrégation, sans charger aucune entité. */
@Component
@RequiredArgsConstructor
public class TensionQuartierPersistenceAdapter implements LoadTensionQuartierPort {

    private final TensionQuartierJpaRepository tensionQuartierJpaRepository;

    @Override
    public Optional<TensionQuartier> loadPour(UUID quartierId, LocalDateTime debut, LocalDateTime fin) {
        return tensionQuartierJpaRepository.mesurer(quartierId, debut, fin)
            .map(ligne -> new TensionQuartier(
                quartierId, ligne.getNom(), ligne.getVille(), ligne.getDemandes(), ligne.getPrestataires()));
    }
}

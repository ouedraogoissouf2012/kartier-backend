package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadBilanLitigesParLotPort;
import com.kartier.application.port.out.LoadBilanLitigesPort;
import com.kartier.domain.model.trustscore.BilanLitiges;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository.BilanLitigesLigne;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository.BilanLitigesParPrestataire;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bilan des litiges d'un prestataire pour le Trust Score (#9) : une requête d'agrégation ; une seule aussi pour un lot
 * de prestataires, quel que soit leur nombre (recherche classée, #13).
 */
@Component
@RequiredArgsConstructor
public class BilanLitigesPersistenceAdapter implements LoadBilanLitigesPort, LoadBilanLitigesParLotPort {

    private static final BilanLitiges AUCUNE_PRESTATION = new BilanLitiges(0, 0);

    private final LitigeJpaRepository litigeJpaRepository;

    @Override
    public BilanLitiges loadPourPrestataire(UUID prestataireId, LocalDateTime clotureAuPlusTard) {
        BilanLitigesLigne ligne = litigeJpaRepository.bilanPourPrestataire(prestataireId, clotureAuPlusTard);
        return new BilanLitiges(ligne.getPrestations(), ligne.getPertes());
    }

    @Override
    public Map<UUID, BilanLitiges> loadPourPrestataires(Set<UUID> prestataireIds, LocalDateTime clotureAuPlusTard) {
        if (prestataireIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BilanLitiges> lus = new HashMap<>();
        for (BilanLitigesParPrestataire ligne : litigeJpaRepository.bilanPourPrestataires(prestataireIds, clotureAuPlusTard)) {
            lus.put(ligne.getPrestataireId(), new BilanLitiges(ligne.getPrestations(), ligne.getPertes()));
        }
        Map<UUID, BilanLitiges> parPrestataire = new LinkedHashMap<>();
        for (UUID prestataire : prestataireIds) {
            parPrestataire.put(prestataire, lus.getOrDefault(prestataire, AUCUNE_PRESTATION));
        }
        return parPrestataire;
    }
}

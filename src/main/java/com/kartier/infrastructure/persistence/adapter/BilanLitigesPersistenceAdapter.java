package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadBilanLitigesPort;
import com.kartier.domain.model.trustscore.BilanLitiges;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository.BilanLitigesLigne;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

/** Bilan des litiges d'un prestataire pour le Trust Score (#9) : une requête d'agrégation. */
@Component
@RequiredArgsConstructor
public class BilanLitigesPersistenceAdapter implements LoadBilanLitigesPort {

    private final LitigeJpaRepository litigeJpaRepository;

    @Override
    public BilanLitiges loadPourPrestataire(UUID prestataireId, LocalDateTime clotureAuPlusTard) {
        BilanLitigesLigne ligne = litigeJpaRepository.bilanPourPrestataire(prestataireId, clotureAuPlusTard);
        return new BilanLitiges(ligne.getPrestations(), ligne.getPertes());
    }
}

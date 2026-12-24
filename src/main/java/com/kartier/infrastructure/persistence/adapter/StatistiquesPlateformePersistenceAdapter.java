package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadStatistiquesPlateformePort;
import com.kartier.domain.model.StatistiquesPlateforme;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StatistiquesPlateformePersistenceAdapter implements LoadStatistiquesPlateformePort {

    private final UserJpaRepository userJpaRepository;
    private final ServiceOffertJpaRepository serviceOffertJpaRepository;
    private final DemandeJpaRepository demandeJpaRepository;

    @Override
    public StatistiquesPlateforme load() {
        return new StatistiquesPlateforme(
            userJpaRepository.count(),
            userJpaRepository.countByRole(UserRole.PRESTATAIRE),
            userJpaRepository.countByRole(UserRole.CLIENT),
            serviceOffertJpaRepository.count(),
            demandeJpaRepository.count()
        );
    }
}

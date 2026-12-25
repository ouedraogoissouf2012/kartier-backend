package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.EffacerPositionSuiviPort;
import com.kartier.application.port.out.LoadPositionSuiviPort;
import com.kartier.application.port.out.SavePositionSuiviPort;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.infrastructure.persistence.entity.PositionSuiviEntity;
import com.kartier.infrastructure.persistence.repository.PositionSuiviJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistance des positions de suivi (#11) : une ligne par demande, remplacée à chaque publication (upsert
 * PostgreSQL), effacée à la clôture de la demande ou par la purge. Les écritures exigent la transaction du use case
 * ({@link Propagation#MANDATORY}) : la position s'écrit et s'efface avec le reste de l'opération, ou pas du tout.
 */
@Component
@RequiredArgsConstructor
public class PositionSuiviPersistenceAdapter implements LoadPositionSuiviPort, SavePositionSuiviPort, EffacerPositionSuiviPort {

    private final PositionSuiviJpaRepository repository;

    @Override
    public Optional<PositionSuivi> findByDemandeId(UUID demandeId) {
        return repository.findById(demandeId).map(PositionSuiviPersistenceAdapter::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enregistrer(PositionSuivi position) {
        repository.enregistrer(position.demandeId(), position.coordonnees().latitude(), position.coordonnees().longitude(),
            position.recueLe());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void effacer(UUID demandeId) {
        repository.effacer(demandeId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int effacerRecuesJusquA(LocalDateTime limite) {
        return repository.effacerRecuesJusquA(limite);
    }

    private static PositionSuivi toDomain(PositionSuiviEntity e) {
        return new PositionSuivi(e.getDemandeId(), new GeoLocation(e.getLatitude(), e.getLongitude()), e.getRecueLe());
    }
}

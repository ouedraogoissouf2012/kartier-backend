package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.ProfilePort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.application.port.out.VerifierQuartierPort;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.User;
import com.kartier.infrastructure.persistence.entity.ServiceOffertEntity;
import com.kartier.infrastructure.persistence.mapper.EvaluationPersistenceMapper;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapper;
import com.kartier.infrastructure.persistence.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProfilePersistenceAdapter implements ProfilePort, UpdateUserPort, VerifierQuartierPort {

    /** Nom affiché d'un évaluateur introuvable. */
    static final String NOM_INCONNU = "Inconnu";

    private final ServiceOffertJpaRepository serviceRepo;
    private final EvaluationJpaRepository evaluationRepo;
    private final QuartierJpaRepository quartierRepo;
    private final UserJpaRepository userRepo;
    private final UserPersistenceMapper userMapper;

    // ---- ProfilePort ----

    @Override
    public List<ServiceOffert> findServicesByPrestataire(UUID prestataireId) {
        return serviceRepo.findByPrestataireId(prestataireId).stream()
            .map(this::toServiceDomain)
            .toList();
    }

    @Override
    public List<Evaluation> findEvaluationsReveleesByEvalue(UUID evalueId, LocalDateTime instant) {
        return evaluationRepo.findReveleesRecues(evalueId, instant).stream()
            .map(ProfilePersistenceAdapter::toEvalDomain)
            .toList();
    }

    @Override
    public Double findNoteMoyenneRevelee(UUID evalueId, LocalDateTime instant) {
        return evaluationRepo.noteMoyenneRevelee(evalueId, instant);
    }

    @Override
    public long countEvaluationsRevelees(UUID evalueId, LocalDateTime instant) {
        return evaluationRepo.compterReveleesRecues(evalueId, instant);
    }

    @Override
    public String findQuartierNom(UUID quartierId) {
        return quartierRepo.findById(quartierId)
            .map(q -> q.getNom() + ", " + q.getVille())
            .orElse("Quartier inconnu");
    }

    // ---- VerifierQuartierPort ----

    @Override
    public boolean existe(UUID quartierId) {
        return quartierRepo.existsById(quartierId);
    }

    // ---- UpdateUserPort ----

    @Override
    public User update(User user) {
        var entity = userMapper.toEntity(user);
        return userMapper.toDomain(userRepo.save(entity));
    }

    // ---- Mappers privés ----

    private ServiceOffert toServiceDomain(ServiceOffertEntity e) {
        return ServiceOffert.builder()
            .id(e.getId())
            .prestataireId(e.getPrestataireId())
            .categorie(e.getCategorie())
            .titre(e.getTitre())
            .description(e.getDescription())
            .tarif(e.getTarif())
            .disponible(e.isDisponible())
            .createdAt(e.getCreatedAt())
            .build();
    }

    /** Le nom de l'évaluateur est lu par la même instruction que l'évaluation (#31) ; « Inconnu » s'il est introuvable. */
    private static Evaluation toEvalDomain(EvaluationAvecEvaluateur lue) {
        String evaluateurNom = lue.evaluateurNom() != null ? lue.evaluateurNom() : NOM_INCONNU;
        return EvaluationPersistenceMapper.versDomaine(lue.evaluation(), evaluateurNom);
    }
}

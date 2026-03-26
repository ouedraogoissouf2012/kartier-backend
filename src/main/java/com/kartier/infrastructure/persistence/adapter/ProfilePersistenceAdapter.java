package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.ProfilePort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.User;
import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import com.kartier.infrastructure.persistence.entity.ServiceOffertEntity;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapper;
import com.kartier.infrastructure.persistence.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProfilePersistenceAdapter implements ProfilePort, UpdateUserPort {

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
    public List<Evaluation> findEvaluationsByEvalue(UUID evalueId) {
        return evaluationRepo.findByEvalueIdOrderByCreatedAtDesc(evalueId).stream()
            .map(this::toEvalDomain)
            .toList();
    }

    @Override
    public Evaluation saveEvaluation(Evaluation evaluation) {
        EvaluationEntity entity = EvaluationEntity.builder()
            .evaluateurId(evaluation.getEvaluateurId())
            .evalueId(evaluation.getEvalueId())
            .demandeId(evaluation.getDemandeId())
            .note((short) evaluation.getNote())
            .commentaire(evaluation.getCommentaire())
            .build();
        return toEvalDomain(evaluationRepo.save(entity));
    }

    @Override
    public Double findNoteMoyenne(UUID evalueId) {
        return evaluationRepo.findNoteMoyenne(evalueId);
    }

    @Override
    public long countEvaluations(UUID evalueId) {
        return evaluationRepo.countByEvalueId(evalueId);
    }

    @Override
    public String findQuartierNom(UUID quartierId) {
        return quartierRepo.findById(quartierId)
            .map(q -> q.getNom() + ", " + q.getVille())
            .orElse("Quartier inconnu");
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

    private Evaluation toEvalDomain(EvaluationEntity e) {
        String evaluateurNom = userRepo.findById(e.getEvaluateurId())
            .map(u -> u.getNom()).orElse("Inconnu");

        return Evaluation.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .evaluateurId(e.getEvaluateurId())
            .evaluateurNom(evaluateurNom)
            .evalueId(e.getEvalueId())
            .note(e.getNote())
            .commentaire(e.getCommentaire())
            .createdAt(e.getCreatedAt())
            .build();
    }
}

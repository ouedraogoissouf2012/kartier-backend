package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EvaluationJpaRepository extends JpaRepository<EvaluationEntity, UUID> {

    List<EvaluationEntity> findByEvalueIdOrderByCreatedAtDesc(UUID evalueId);

    @Query("SELECT AVG(e.note) FROM EvaluationEntity e WHERE e.evalueId = :id")
    Double findNoteMoyenne(@Param("id") UUID evalueId);

    long countByEvalueId(UUID evalueId);
}

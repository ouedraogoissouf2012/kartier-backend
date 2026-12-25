package com.kartier.infrastructure.persistence.mapper;

import com.kartier.domain.model.Evaluation;
import com.kartier.infrastructure.persistence.entity.EvaluationEntity;

/**
 * Conversion entre {@link Evaluation} et {@link EvaluationEntity}, partagée par les adapters qui lisent ou écrivent
 * des évaluations : un champ ajouté (comme {@code revealedAt}, #7) ne peut pas être oublié par l'un d'eux.
 */
public final class EvaluationPersistenceMapper {

    private EvaluationPersistenceMapper() {
    }

    /** Entité à insérer : l'identifiant reste celui du domaine (absent pour une nouvelle évaluation). */
    public static EvaluationEntity versEntite(Evaluation evaluation) {
        return EvaluationEntity.builder()
            .id(evaluation.getId())
            .demandeId(evaluation.getDemandeId())
            .evaluateurId(evaluation.getEvaluateurId())
            .evalueId(evaluation.getEvalueId())
            .note((short) evaluation.getNote())
            .commentaire(evaluation.getCommentaire())
            .createdAt(evaluation.getCreatedAt())
            .revealedAt(evaluation.getRevealedAt())
            .build();
    }

    /** {@code evaluateurNom} : nom à afficher, ou {@code null} quand l'appelant n'en a pas besoin. */
    public static Evaluation versDomaine(EvaluationEntity entite, String evaluateurNom) {
        return Evaluation.builder()
            .id(entite.getId())
            .demandeId(entite.getDemandeId())
            .evaluateurId(entite.getEvaluateurId())
            .evaluateurNom(evaluateurNom)
            .evalueId(entite.getEvalueId())
            .note(entite.getNote())
            .commentaire(entite.getCommentaire())
            .createdAt(entite.getCreatedAt())
            .revealedAt(entite.getRevealedAt())
            .build();
    }
}

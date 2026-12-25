package com.kartier.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ligne de {@code evaluations}. Les deux dates viennent du domaine, donc de l'horloge de l'application (#7) : la
 * réponse HTTP et la ligne relue portent la même valeur, et la révélation se compare à la même horloge.
 */
@Entity
@Table(name = "evaluations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EvaluationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "demande_id", nullable = false)
    private UUID demandeId;

    @Column(name = "evaluateur_id", nullable = false)
    private UUID evaluateurId;

    @Column(name = "evalue_id", nullable = false)
    private UUID evalueId;

    @Column(nullable = false, columnDefinition = "SMALLINT")
    private short note;

    @Column(length = 500)
    private String commentaire;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Instant à partir duquel la note est visible de l'autre partie et du public (#7). */
    @Column(name = "revealed_at", nullable = false)
    private LocalDateTime revealedAt;
}

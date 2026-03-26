package com.kartier.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "evaluations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EvaluationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "demande_id")
    private UUID demandeId;

    @Column(name = "evaluateur_id", nullable = false)
    private UUID evaluateurId;

    @Column(name = "evalue_id", nullable = false)
    private UUID evalueId;

    @Column(nullable = false, columnDefinition = "SMALLINT")
    private short note;

    @Column(length = 500)
    private String commentaire;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}

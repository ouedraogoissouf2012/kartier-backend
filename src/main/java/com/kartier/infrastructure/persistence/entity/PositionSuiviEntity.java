package com.kartier.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code positions_suivi} (V16) : au plus une ligne par demande, la dernière position reçue. Lue par JPA,
 * écrite uniquement par les requêtes de {@code PositionSuiviJpaRepository} (upsert atomique, effacements). La date
 * vient de l'horloge de l'application, pas d'un {@code @CreationTimestamp}.
 */
@Entity
@Table(name = "positions_suivi")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PositionSuiviEntity {

    @Id
    @Column(name = "demande_id", nullable = false, updatable = false)
    private UUID demandeId;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(name = "recue_le", nullable = false)
    private LocalDateTime recueLe;
}

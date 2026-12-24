package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.StatutDevis;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code devis} (V13). Seuls le statut et la date de clôture changent après l'insertion, et uniquement par
 * la mise à jour conditionnelle de {@code DevisJpaRepository#cloturerSiPropose} ; les autres colonnes sont figées.
 * Les dates viennent du domaine (horloge de l'application), pas d'un {@code @CreationTimestamp}.
 */
@Entity
@Table(name = "devis")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DevisEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "demande_id", nullable = false, updatable = false)
    private UUID demandeId;

    @Column(name = "prestataire_id", nullable = false, updatable = false)
    private UUID prestataireId;

    @Column(name = "montant_xof", nullable = false, updatable = false)
    private long montantXof;

    @Column(nullable = false, length = 1000, updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutDevis statut;

    @Column(name = "propose_le", nullable = false, updatable = false)
    private LocalDateTime proposeLe;

    @Column(name = "expire_le", nullable = false, updatable = false)
    private LocalDateTime expireLe;

    @Column(name = "cloture_le")
    private LocalDateTime clotureLe;
}

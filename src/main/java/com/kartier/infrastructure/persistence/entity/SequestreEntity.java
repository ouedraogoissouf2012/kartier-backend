package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.StatutReglement;
import com.kartier.domain.model.sequestre.StatutSequestre;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code transactions} (V23) : les séquestres (#5). Insérée par JPA ; ensuite, seules les colonnes d'encaissement,
 * de clôture et de règlement changent, et uniquement par les mises à jour conditionnelles de
 * {@code SequestreJpaRepository}. Les dates viennent du domaine (horloge de l'application), pas d'un
 * {@code @CreationTimestamp}.
 */
@Entity
@Table(name = "transactions")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SequestreEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "demande_id", nullable = false, updatable = false)
    private UUID demandeId;

    @Column(name = "devis_id", nullable = false, updatable = false)
    private UUID devisId;

    @Column(name = "client_id", nullable = false, updatable = false)
    private UUID clientId;

    @Column(name = "prestataire_id", nullable = false, updatable = false)
    private UUID prestataireId;

    @Column(name = "montant_xof", nullable = false, updatable = false)
    private long montantXof;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutSequestre statut;

    @Column(name = "cree_le", nullable = false, updatable = false)
    private LocalDateTime creeLe;

    @Column(name = "reference_encaissement", length = 100)
    private String referenceEncaissement;

    @Column(name = "encaisse_le")
    private LocalDateTime encaisseLe;

    @Enumerated(EnumType.STRING)
    @Column(name = "motif_cloture", length = 30)
    private MotifCloture motifCloture;

    @Column(name = "clos_le")
    private LocalDateTime closLe;

    @Column(name = "part_prestataire_xof")
    private Long partPrestataireXof;

    @Column(name = "part_client_xof")
    private Long partClientXof;

    @Column(name = "litige_id")
    private UUID litigeId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private StatutReglement reglement;

    @Column(name = "reference_reglement", length = 100)
    private String referenceReglement;

    @Column(name = "reglement_transmis_le")
    private LocalDateTime reglementTransmisLe;
}

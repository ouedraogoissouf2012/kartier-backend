package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.StatutLitige;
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
 * Table {@code disputes} (V19). Insérée par JPA ; ensuite, seules les colonnes d'étape et de décision changent, et
 * uniquement par la mise à jour conditionnelle de {@code LitigeJpaRepository#enregistrerSiStatut}. Les dates viennent
 * du domaine (horloge de l'application), pas d'un {@code @CreationTimestamp}.
 */
@Entity
@Table(name = "disputes")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LitigeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "demande_id", nullable = false, updatable = false)
    private UUID demandeId;

    @Column(name = "auteur_id", nullable = false, updatable = false)
    private UUID auteurId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_auteur", nullable = false, length = 20, updatable = false)
    private ParticipantDemande roleAuteur;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private MotifLitige motif;

    @Column(nullable = false, length = 1000, updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutLitige statut;

    @Column(name = "ouvert_le", nullable = false, updatable = false)
    private LocalDateTime ouvertLe;

    @Column(name = "mediation_le")
    private LocalDateTime mediationLe;

    @Enumerated(EnumType.STRING)
    @Column(name = "mediation_demandee_par", length = 20)
    private ActeurLitige mediationDemandeePar;

    @Column(name = "arbitrage_le")
    private LocalDateTime arbitrageLe;

    @Enumerated(EnumType.STRING)
    @Column(name = "arbitrage_demande_par", length = 20)
    private ActeurLitige arbitrageDemandePar;

    @Column(name = "clos_le")
    private LocalDateTime closLe;

    @Enumerated(EnumType.STRING)
    @Column(name = "en_faveur_de", length = 20)
    private BeneficiaireDecision enFaveurDe;

    @Column(name = "part_prestataire_pourcent", columnDefinition = "SMALLINT")
    private Short partPrestatairePourcent;

    @Column(length = 2000)
    private String motivation;

    @Column(name = "decide_par")
    private UUID decidePar;
}

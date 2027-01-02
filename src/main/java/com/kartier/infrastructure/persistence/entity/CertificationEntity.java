package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.certification.StatutCertification;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code certifications} (V28). La clé primaire est l'identifiant du prestataire, fournie par le domaine : sans
 * {@link Persistable}, Spring Data ferait un {@code merge}, qui transformerait une seconde « première demande »
 * concurrente en mise à jour silencieuse au lieu de buter sur la clé primaire. Après l'insertion, le dossier ne change
 * que par la mise à jour conditionnelle de {@code CertificationJpaRepository#remplacerSiInchange}.
 */
@Entity
@Table(name = "certifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CertificationEntity implements Persistable<UUID> {

    @Id
    @Column(name = "prestataire_id", nullable = false, updatable = false)
    private UUID prestataireId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutCertification statut;

    @Column(name = "demandee_le", nullable = false)
    private LocalDateTime demandeeLe;

    @Column(name = "prise_en_revue_le")
    private LocalDateTime priseEnRevueLe;

    @Column(name = "prise_en_revue_par")
    private UUID priseEnRevuePar;

    @Column(name = "decidee_le")
    private LocalDateTime decideeLe;

    @Column(name = "decidee_par")
    private UUID decideePar;

    @Column(name = "motif_refus", length = 400)
    private String motifRefus;

    /** Vrai pour une première demande : l'enregistrement est alors une insertion, jamais une fusion. */
    @Transient
    @Builder.Default
    private boolean nouveau = false;

    @Override
    public UUID getId() {
        return prestataireId;
    }

    @Override
    public boolean isNew() {
        return nouveau;
    }
}

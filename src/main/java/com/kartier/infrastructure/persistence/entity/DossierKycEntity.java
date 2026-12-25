package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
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
 * Table {@code kyc_dossiers} (V15). La clé primaire est l'identifiant du prestataire, fournie par le domaine : sans
 * {@link Persistable}, Spring Data ferait un {@code merge}, qui transformerait une seconde « première soumission »
 * concurrente en mise à jour silencieuse au lieu de buter sur la clé primaire. Après l'insertion, le dossier ne
 * change que par la mise à jour conditionnelle de {@code DossierKycJpaRepository#remplacerSiInchange}.
 */
@Entity
@Table(name = "kyc_dossiers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DossierKycEntity implements Persistable<UUID> {

    @Id
    @Column(name = "prestataire_id", nullable = false, updatable = false)
    private UUID prestataireId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutKyc statut;

    @Column(name = "cle_document", nullable = false, length = 36)
    private String cleDocument;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_document", nullable = false, length = 10)
    private TypeDocumentKyc typeDocument;

    @Column(name = "soumis_le", nullable = false)
    private LocalDateTime soumisLe;

    @Column(name = "decide_le")
    private LocalDateTime decideLe;

    @Column(name = "decide_par")
    private UUID decidePar;

    @Column(name = "motif_refus", length = 400)
    private String motifRefus;

    /** Vrai pour une première soumission : l'enregistrement est alors une insertion, jamais une fusion. */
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

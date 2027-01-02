package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.vo.Tarif;
import com.kartier.infrastructure.persistence.converter.TarifConverter;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "services_offerts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceOffertEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "prestataire_id", nullable = false)
    private UUID prestataireId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategorieService categorie;

    @Column(nullable = false, length = 150)
    private String titre;

    @Column(length = 1000)
    private String description;

    /** Francs CFA entiers (BIGINT, V27) ; {@code null} : prix à discuter. */
    @Convert(converter = TarifConverter.class)
    private Tarif tarif;

    @Builder.Default
    @Column(nullable = false)
    private boolean disponible = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}

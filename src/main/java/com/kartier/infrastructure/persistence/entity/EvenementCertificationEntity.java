package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.certification.StatutCertification;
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
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code certification_historique} (V28) : une ligne par action survenue sur un dossier de badge, en ajout seul.
 * Aucune méthode de modification n'existe côté application — l'adapter n'expose que l'ajout et la lecture.
 */
@Entity
@Table(name = "certification_historique")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvenementCertificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "prestataire_id", nullable = false, updatable = false)
    private UUID prestataireId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutCertification statut;

    @Column(name = "auteur_id", nullable = false, updatable = false)
    private UUID auteurId;

    @Column(length = 400)
    private String motif;

    @Column(name = "survenu_le", nullable = false, updatable = false)
    private LocalDateTime survenuLe;
}

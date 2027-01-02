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
 * Table {@code sessions_video} (V30, #40) : le journal des consultations vidéo. Une ligne par session — qui a
 * proposé, qui était invité, quand, et comment elle s'est terminée.
 *
 * <p>Aucun contenu de signal : SDP et candidats ICE portent les adresses IP des deux appareils et ne sont pas
 * conservés (ADR 0019).
 *
 * <p>Le statut est une chaîne, pas un {@code @Enumerated} : la contrainte {@code ck_session_video_statut} de V30 est
 * la référence, et une valeur inconnue doit échouer à l'écriture plutôt qu'au mapping (convention du dépôt, V9).
 */
@Entity
@Table(name = "sessions_video")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class SessionVideoEntity {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "demande_id", nullable = false, updatable = false)
    private UUID demandeId;

    @Column(name = "initiateur_id", nullable = false, updatable = false)
    private UUID initiateurId;

    @Column(name = "destinataire_id", nullable = false, updatable = false)
    private UUID destinataireId;

    @Column(nullable = false, length = 20)
    private String statut;

    @Column(name = "proposee_le", nullable = false, updatable = false)
    private LocalDateTime proposeeLe;

    @Column(name = "rejointe_le")
    private LocalDateTime rejointeLe;

    @Column(name = "close_le")
    private LocalDateTime closeLe;
}

package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.FormatAudio;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code messages} (V5, V17). Un texte a un {@code contenu} ; un message vocal (#12) a la clé opaque de son
 * fichier, son format et sa durée mesurée, et pas de contenu. La date vient du domaine (horloge de l'application),
 * pas d'un {@code @CreationTimestamp} : la réponse et la diffusion temps réel portent la date enregistrée.
 */
@Entity
@Table(name = "messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MessageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "auteur_id", nullable = false)
    private UUID auteurId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private TypeMessage type;

    @Column(columnDefinition = "TEXT")
    private String contenu;

    @Column(name = "cle_audio", length = 36, updatable = false)
    private String cleAudio;

    @Enumerated(EnumType.STRING)
    @Column(name = "format_audio", length = 10, updatable = false)
    private FormatAudio formatAudio;

    @Column(name = "duree_audio_ms", updatable = false)
    private Integer dureeAudioMs;

    @Builder.Default
    @Column(nullable = false)
    private boolean lu = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}

package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.notification.CanalNotification;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Table {@code notification_canaux_refuses} (V29) : une ligne par canal refusé. Aucune ligne ne signifie « tout
 * accepté », donc un canal ajouté plus tard l'est aussi, sans migration ni réglage à reprendre.
 */
@Entity
@Table(name = "notification_canaux_refuses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CanalRefuseEntity {

    @EmbeddedId
    private Cle cle;

    @Column(name = "refuse_le", nullable = false)
    private LocalDateTime refuseLe;

    /** Clé composite (utilisateur, canal). */
    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @EqualsAndHashCode
    public static class Cle implements Serializable {

        @Column(name = "utilisateur_id", nullable = false, updatable = false)
        private UUID utilisateurId;

        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20, updatable = false)
        private CanalNotification canal;
    }
}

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
 * Table {@code notification_envois} (V29) : une ligne par couple (notification, canal), qui est aussi sa clé
 * primaire. C'est cette clé qui départage deux instances de l'application escaladant la même notification : la
 * seconde insertion viole la clé primaire, et cette violation vaut « quelqu'un d'autre s'en charge ».
 */
@Entity
@Table(name = "notification_envois")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EnvoiNotificationEntity {

    @EmbeddedId
    private Cle cle;

    @Column(name = "tente_le", nullable = false)
    private LocalDateTime tenteLe;

    /** {@code null} entre la réservation et la réponse du fournisseur, puis ENVOYE ou INDISPONIBLE. */
    @Column(length = 20)
    private String issue;

    @Column(length = 300)
    private String detail;

    /** Clé composite (notification, canal). */
    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @EqualsAndHashCode
    public static class Cle implements Serializable {

        @Column(name = "notification_id", nullable = false, updatable = false)
        private UUID notificationId;

        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20, updatable = false)
        private CanalNotification canal;
    }
}

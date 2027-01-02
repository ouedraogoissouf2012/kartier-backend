package com.kartier.infrastructure.persistence.entity;

import com.kartier.domain.model.UserRole;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ligne de {@code users}. {@link DynamicUpdate} : une mise à jour n'écrit que les colonnes que le use case a changées
 * (#29). Sans cela, la fusion de l'entité entière ({@code UpdateUserPort}) réécrivait toutes les colonnes lues au début de
 * la transaction : une modification de profil qui chevauche une désactivation remettait {@code actif} à vrai et la version
 * des jetons à l'ancienne, et les jetons révoqués revivaient ({@code DesactivationConcurrenteIT}).
 */
@Entity
@DynamicUpdate
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String nom;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(length = 20)
    private String telephone;

    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Column(name = "photo_url", length = 500)
    private String photoUrl;

    @Column(name = "quartier_id")
    private UUID quartierId;

    @Builder.Default
    @Column(nullable = false)
    private boolean actif = true;

    @Builder.Default
    @Column(nullable = false)
    private boolean verifie = false;

    /** Version des jetons du compte (#29, V25) : portée par chaque jeton, incrémentée à chaque (dés)activation. */
    @Column(name = "version_jetons", nullable = false)
    private int versionJetons;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}

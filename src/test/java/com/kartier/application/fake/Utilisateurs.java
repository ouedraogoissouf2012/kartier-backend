package com.kartier.application.fake;

import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;

import java.time.LocalDateTime;
import java.util.UUID;

/** Utilisateurs de test dont chaque champ est renseigné (une nouvelle instance à chaque appel). */
public final class Utilisateurs {

    private Utilisateurs() {
    }

    public static User client(UUID id) {
        return complet(id, "Awa Cliente", "awa@example.test", UserRole.CLIENT);
    }

    public static User prestataire(UUID id) {
        return complet(id, "Yao Prestataire", "yao@example.test", UserRole.PRESTATAIRE);
    }

    public static User admin(UUID id) {
        return complet(id, "Admin Kartier", "admin@example.test", UserRole.ADMIN);
    }

    private static User complet(UUID id, String nom, String email, UserRole role) {
        return User.builder()
            .id(id)
            .nom(nom)
            .email(email)
            .telephone("0700000000")
            .password("empreinte:secret123")
            .role(role)
            .photoUrl("https://cdn.example.test/" + id + ".jpg")
            .quartierId(UUID.fromString("55555555-5555-5555-5555-555555555555"))
            .actif(true)
            .verifie(true)
            .versionJetons(2)
            .createdAt(LocalDateTime.of(2026, 1, 10, 9, 0))
            .updatedAt(LocalDateTime.of(2026, 6, 1, 9, 0))
            .build();
    }
}

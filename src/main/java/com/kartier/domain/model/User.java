package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class User {

    private UUID id;
    private String nom;
    private String email;
    private String telephone;
    private String password;
    private UserRole role;
    private String photoUrl;
    private UUID quartierId;
    private boolean actif;
    private boolean verifie;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // Constructeur privé — on passe par le builder
    private User() {}

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builder pré-rempli avec une copie de tous les champs de cet utilisateur : la façon sûre
     * de produire une version modifiée sans perdre de donnée. Tout champ ajouté à {@code User}
     * doit être recopié ici ({@code UserTest} échoue sinon).
     */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .nom(nom)
            .email(email)
            .telephone(telephone)
            .password(password)
            .role(role)
            .photoUrl(photoUrl)
            .quartierId(quartierId)
            .actif(actif)
            .verifie(verifie)
            .createdAt(createdAt)
            .updatedAt(updatedAt);
    }

    // Méthodes métier
    public boolean isClient() {
        return UserRole.CLIENT.equals(this.role);
    }

    public boolean isPrestataire() {
        return UserRole.PRESTATAIRE.equals(this.role);
    }

    public boolean isAdmin() {
        return UserRole.ADMIN.equals(this.role);
    }

    public void desactiver() {
        this.actif = false;
    }

    // Getters
    public UUID getId() { return id; }
    public String getNom() { return nom; }
    public String getEmail() { return email; }
    public String getTelephone() { return telephone; }
    public String getPassword() { return password; }
    public UserRole getRole() { return role; }
    public String getPhotoUrl() { return photoUrl; }
    public UUID getQuartierId() { return quartierId; }
    public boolean isActif() { return actif; }
    public boolean isVerifie() { return verifie; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public static class Builder {
        private final User user = new User();

        public Builder id(UUID id) { user.id = id; return this; }
        public Builder nom(String nom) { user.nom = nom; return this; }
        public Builder email(String email) { user.email = email; return this; }
        public Builder telephone(String telephone) { user.telephone = telephone; return this; }
        public Builder password(String password) { user.password = password; return this; }
        public Builder role(UserRole role) { user.role = role; return this; }
        public Builder photoUrl(String photoUrl) { user.photoUrl = photoUrl; return this; }
        public Builder quartierId(UUID quartierId) { user.quartierId = quartierId; return this; }
        public Builder actif(boolean actif) { user.actif = actif; return this; }
        public Builder verifie(boolean verifie) { user.verifie = verifie; return this; }
        public Builder createdAt(LocalDateTime createdAt) { user.createdAt = createdAt; return this; }
        public Builder updatedAt(LocalDateTime updatedAt) { user.updatedAt = updatedAt; return this; }

        public User build() { return user; }
    }
}

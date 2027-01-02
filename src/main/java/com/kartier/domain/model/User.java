package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Compte d'un utilisateur.
 *
 * <p>Le code applicatif ne le construit jamais champ par champ : un compte neuf naît d'une fabrique ({@link #inscrire},
 * {@link #nouvelAdministrateur}) et chaque modification passe par une méthode métier qui renvoie une nouvelle version
 * en conservant tous les champs qu'elle ne vise pas. Une reconstruction manuelle finit par oublier un champ :
 * c'est ainsi que la modification du profil et la bascule de l'activation remettaient « vérifié » à faux (#26).
 * Le {@link Builder} reste réservé au domaine, à l'adapter de persistance qui relit un compte en base, et aux tests ;
 * {@code UtilisateurArchitectureTest} l'interdit ailleurs.
 *
 * <p>La version des jetons (#29, ADR 0010) est portée par chaque jeton émis ; toute activation ou désactivation l'incrémente,
 * et un jeton d'une autre version n'ouvre plus de session ({@link EtatCompte#admettre}).
 */
public class User {

    private static final String NOM_ADMINISTRATEUR = "Administrateur";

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
    private int versionJetons;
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
            .versionJetons(versionJetons)
            .createdAt(createdAt)
            .updatedAt(updatedAt);
    }

    // Fabriques : un compte neuf, sans identifiant ni dates (attribués à l'enregistrement)

    /**
     * Compte ouvert par l'inscription publique : actif et non vérifié (seul un administrateur vérifie un compte), sans
     * photo ni quartier. Le contrôle du rôle ouvert à l'inscription reste au use case (#20).
     *
     * @param empreinteMotDePasse le mot de passe déjà haché, jamais en clair
     */
    public static User inscrire(String nom, String email, String telephone, String empreinteMotDePasse, UserRole role) {
        return builder()
            .nom(nom)
            .email(email)
            .telephone(telephone)
            .password(empreinteMotDePasse)
            .role(role)
            .actif(true)
            .build();
    }

    /**
     * Administrateur créé par l'amorçage (#23) : actif, non vérifié, sans téléphone, photo ni quartier.
     *
     * @param empreinteMotDePasse le mot de passe déjà haché, jamais en clair
     */
    public static User nouvelAdministrateur(String email, String empreinteMotDePasse) {
        return builder()
            .nom(NOM_ADMINISTRATEUR)
            .email(email)
            .password(empreinteMotDePasse)
            .role(UserRole.ADMIN)
            .actif(true)
            .build();
    }

    // Modifications : chacune renvoie une nouvelle version et conserve tout ce qu'elle ne vise pas (#26)

    /**
     * Profil modifié par son titulaire : nom, téléphone, photo et quartier ; un argument {@code null} garde la valeur
     * actuelle. Ni l'email, ni le mot de passe, ni le rôle, ni l'activation, ni la vérification, ni les dates ne changent.
     */
    public User modifierProfil(String nouveauNom, String nouveauTelephone, String nouvellePhotoUrl, UUID nouveauQuartierId) {
        return toBuilder()
            .nom(nouveauNom != null ? nouveauNom : nom)
            .telephone(nouveauTelephone != null ? nouveauTelephone : telephone)
            .photoUrl(nouvellePhotoUrl != null ? nouvellePhotoUrl : photoUrl)
            .quartierId(nouveauQuartierId != null ? nouveauQuartierId : quartierId)
            .build();
    }

    /**
     * Compte désactivé s'il était actif, réactivé sinon, et nouvelle version des jetons : les jetons émis avant ne servent
     * plus, même après une réactivation (#29). Rien d'autre ne change.
     */
    public User basculerActivation() {
        return toBuilder().actif(!actif).versionJetons(versionJetons + 1).build();
    }

    /** Compte vérifié s'il ne l'était pas, vérification retirée sinon ; rien d'autre ne change. */
    public User basculerVerification() {
        return toBuilder().verifie(!verifie).build();
    }

    /**
     * Compte vérifié, qu'il l'ait déjà été ou non ; rien d'autre ne change. Idempotent, contrairement à
     * {@link #basculerVerification()} : l'attribution du badge « Artisan Certifié Kartier » (#38) marque le compte
     * vérifié, et rejouer la même attribution ne doit pas le démarquer. Le même exemplaire est renvoyé si rien ne
     * change : aucune écriture inutile.
     */
    public User marquerVerifie() {
        return verifie ? this : toBuilder().verifie(true).build();
    }

    /**
     * Compte réactivé avec un nouveau mot de passe, et nouvelle version des jetons : c'est ainsi que l'amorçage déverrouille
     * un administrateur verrouillé par V12 (#23) ; les jetons émis avec l'ancien mot de passe ne servent plus (#29). Rien
     * d'autre ne change.
     *
     * @param empreinteMotDePasse le nouveau mot de passe déjà haché, jamais en clair
     */
    public User reactiver(String empreinteMotDePasse) {
        return toBuilder().password(empreinteMotDePasse).actif(true).versionJetons(versionJetons + 1).build();
    }

    /** Activation, rôle et version des jetons : ce qui décide si un jeton ouvre encore une session (#29). */
    public EtatCompte etatCompte() {
        return new EtatCompte(actif, role, versionJetons);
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
    public int getVersionJetons() { return versionJetons; }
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
        public Builder versionJetons(int versionJetons) { user.versionJetons = versionJetons; return this; }
        public Builder createdAt(LocalDateTime createdAt) { user.createdAt = createdAt; return this; }
        public Builder updatedAt(LocalDateTime updatedAt) { user.updatedAt = updatedAt; return this; }

        public User build() { return user; }
    }
}

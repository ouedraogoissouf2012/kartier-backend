package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.vo.GeoLocation;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Demande de service d'un client, adressée ou non à un prestataire. Sa position, facultative, est toujours celle d'un
 * point de la Terre : les deux coordonnées ou aucune (#33, {@link GeoLocation#facultative}). Aucune instance ne peut
 * exister autrement : {@link Builder#build()} le contrôle, à la création comme à chaque nouvelle version.
 */
public class Demande {

    private UUID id;
    private UUID clientId;
    private String clientNom;
    private UUID prestataireId;
    private String prestataireNom;
    private CategorieService categorie;
    private String titre;
    private String description;
    private String adresse;
    private Double latitude;
    private Double longitude;
    private StatutDemande statut;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private Demande() {}

    public static Builder builder() { return new Builder(); }

    /** Builder pré-rempli avec une copie de tous les champs ({@code DemandeTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .clientId(clientId)
            .clientNom(clientNom)
            .prestataireId(prestataireId)
            .prestataireNom(prestataireNom)
            .categorie(categorie)
            .titre(titre)
            .description(description)
            .adresse(adresse)
            .latitude(latitude)
            .longitude(longitude)
            .statut(statut)
            .createdAt(createdAt)
            .updatedAt(updatedAt);
    }

    /**
     * Rôle de l'utilisateur dans cette demande, s'il y participe. Si la même personne est à la fois
     * client et prestataire, seuls les droits du client lui sont reconnus (moindre privilège).
     */
    public Optional<ParticipantDemande> participant(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        if (userId.equals(clientId)) {
            return Optional.of(ParticipantDemande.CLIENT);
        }
        if (userId.equals(prestataireId)) {
            return Optional.of(ParticipantDemande.PRESTATAIRE);
        }
        return Optional.empty();
    }

    /**
     * Nouvelle version de la demande au statut {@code cible}, si {@code userId} y participe et que la
     * machine d'états le lui permet (#21). L'appelant étranger est refusé avant tout examen de la
     * transition, pour ne rien lui apprendre de l'état de la demande.
     *
     * @throws AccesDemandeRefuseException        si l'utilisateur ne participe pas, ou si son rôle n'autorise pas la transition
     * @throws TransitionStatutInvalideException  si la transition n'existe pas
     */
    public Demande changerStatut(UUID userId, StatutDemande cible) {
        ParticipantDemande acteur = participant(userId)
            .orElseThrow(AccesDemandeRefuseException::demandeInaccessible);
        // Set.of(...).contains(null) lèverait une NullPointerException : un statut absent est une transition invalide.
        if (cible == null || !statut.suivantsPossibles().contains(cible)) {
            throw new TransitionStatutInvalideException(statut, cible);
        }
        if (!statut.autorisesVers(cible).contains(acteur)) {
            throw AccesDemandeRefuseException.transitionReservee(acteur, cible);
        }
        return toBuilder().statut(cible).build();
    }

    public UUID getId()              { return id; }
    public UUID getClientId()        { return clientId; }
    public String getClientNom()     { return clientNom; }
    public UUID getPrestataireId()   { return prestataireId; }
    public String getPrestataireNom(){ return prestataireNom; }
    public CategorieService getCategorie() { return categorie; }
    public String getTitre()         { return titre; }
    public String getDescription()   { return description; }
    public String getAdresse()       { return adresse; }
    public Double getLatitude()      { return latitude; }
    public Double getLongitude()     { return longitude; }
    public StatutDemande getStatut() { return statut; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public static class Builder {
        private final Demande d = new Demande();

        public Builder id(UUID id)                       { d.id = id; return this; }
        public Builder clientId(UUID clientId)           { d.clientId = clientId; return this; }
        public Builder clientNom(String clientNom)       { d.clientNom = clientNom; return this; }
        public Builder prestataireId(UUID prestataireId) { d.prestataireId = prestataireId; return this; }
        public Builder prestataireNom(String nom)        { d.prestataireNom = nom; return this; }
        public Builder categorie(CategorieService c)     { d.categorie = c; return this; }
        public Builder titre(String titre)               { d.titre = titre; return this; }
        public Builder description(String description)   { d.description = description; return this; }
        public Builder adresse(String adresse)           { d.adresse = adresse; return this; }
        public Builder latitude(Double latitude)         { d.latitude = latitude; return this; }
        public Builder longitude(Double longitude)       { d.longitude = longitude; return this; }
        public Builder statut(StatutDemande statut)      { d.statut = statut; return this; }
        public Builder createdAt(LocalDateTime t)        { d.createdAt = t; return this; }
        public Builder updatedAt(LocalDateTime t)        { d.updatedAt = t; return this; }

        /**
         * @throws CoordonneesInvalidesException si une seule coordonnée est renseignée, ou si elles ne désignent aucun
         *                                       point de la Terre (hors bornes, non finies)
         */
        public Demande build() {
            GeoLocation.facultative(d.latitude, d.longitude);
            return d;
        }
    }
}

package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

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

        public Demande build() { return d; }
    }
}

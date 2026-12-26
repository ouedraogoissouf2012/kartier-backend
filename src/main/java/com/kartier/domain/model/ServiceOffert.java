package com.kartier.domain.model;

import com.kartier.domain.vo.Tarif;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Service publié par un prestataire. Son tarif est un {@link Tarif} (francs CFA entiers, bornés, #33) ou {@code null}
 * (prix à discuter) : un tarif invalide n'existe pas.
 */
public class ServiceOffert {

    private UUID id;
    private UUID prestataireId;
    private String prestataireNom;
    private String prestatairePhotoUrl;
    private Double prestataireLatitude;
    private Double prestataireLongitude;
    private CategorieService categorie;
    private String titre;
    private String description;
    private Tarif tarif;
    private boolean disponible;
    private Double distanceKm;
    private boolean prestataireVerifie;
    private LocalDateTime createdAt;

    private ServiceOffert() {}

    public static Builder builder() { return new Builder(); }

    // Getters
    public UUID getId() { return id; }
    public UUID getPrestataireId() { return prestataireId; }
    public String getPrestataireNom() { return prestataireNom; }
    public String getPrestatairePhotoUrl() { return prestatairePhotoUrl; }
    public Double getPrestataireLatitude() { return prestataireLatitude; }
    public Double getPrestataireLongitude() { return prestataireLongitude; }
    public CategorieService getCategorie() { return categorie; }
    public String getTitre() { return titre; }
    public String getDescription() { return description; }
    /** @return le tarif, ou {@code null} si le prix est à discuter */
    public Tarif getTarif() { return tarif; }
    public boolean isDisponible() { return disponible; }
    public Double getDistanceKm() { return distanceKm; }
    public boolean isPrestataireVerifie() { return prestataireVerifie; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public static class Builder {
        private final ServiceOffert s = new ServiceOffert();

        public Builder id(UUID id) { s.id = id; return this; }
        public Builder prestataireId(UUID id) { s.prestataireId = id; return this; }
        public Builder prestataireNom(String nom) { s.prestataireNom = nom; return this; }
        public Builder prestatairePhotoUrl(String url) { s.prestatairePhotoUrl = url; return this; }
        public Builder prestataireLatitude(Double lat) { s.prestataireLatitude = lat; return this; }
        public Builder prestataireLongitude(Double lon) { s.prestataireLongitude = lon; return this; }
        public Builder categorie(CategorieService c) { s.categorie = c; return this; }
        public Builder titre(String titre) { s.titre = titre; return this; }
        public Builder description(String d) { s.description = d; return this; }
        public Builder tarif(Tarif t) { s.tarif = t; return this; }
        public Builder disponible(boolean d) { s.disponible = d; return this; }
        public Builder distanceKm(Double d) { s.distanceKm = d; return this; }
        public Builder prestataireVerifie(boolean v) { s.prestataireVerifie = v; return this; }
        public Builder createdAt(LocalDateTime t) { s.createdAt = t; return this; }

        public ServiceOffert build() { return s; }
    }
}

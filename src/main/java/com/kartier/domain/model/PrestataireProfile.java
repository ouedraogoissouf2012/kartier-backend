package com.kartier.domain.model;

import java.util.List;
import java.util.UUID;

public class PrestataireProfile {

    private UUID id;
    private String nom;
    private String email;
    private String telephone;
    private String photoUrl;
    private UUID quartierId;
    private String quartierNom;
    private List<ServiceOffert> services;
    private List<Evaluation> evaluations;
    private Double noteMoyenne;
    private long nbEvaluations;
    private boolean certifie;

    private PrestataireProfile() {}

    public static Builder builder() { return new Builder(); }

    public UUID getId() { return id; }
    public String getNom() { return nom; }
    public String getEmail() { return email; }
    public String getTelephone() { return telephone; }
    public String getPhotoUrl() { return photoUrl; }
    public UUID getQuartierId() { return quartierId; }
    public String getQuartierNom() { return quartierNom; }
    public List<ServiceOffert> getServices() { return services; }
    public List<Evaluation> getEvaluations() { return evaluations; }
    public Double getNoteMoyenne() { return noteMoyenne; }
    public long getNbEvaluations() { return nbEvaluations; }
    /** Le prestataire porte le badge « Artisan Certifié Kartier » (#38). */
    public boolean isCertifie() { return certifie; }

    public static class Builder {
        private final PrestataireProfile p = new PrestataireProfile();
        public Builder id(UUID id) { p.id = id; return this; }
        public Builder nom(String nom) { p.nom = nom; return this; }
        public Builder email(String email) { p.email = email; return this; }
        public Builder telephone(String t) { p.telephone = t; return this; }
        public Builder photoUrl(String url) { p.photoUrl = url; return this; }
        public Builder quartierId(UUID id) { p.quartierId = id; return this; }
        public Builder quartierNom(String nom) { p.quartierNom = nom; return this; }
        public Builder services(List<ServiceOffert> s) { p.services = s; return this; }
        public Builder evaluations(List<Evaluation> e) { p.evaluations = e; return this; }
        public Builder noteMoyenne(Double n) { p.noteMoyenne = n; return this; }
        public Builder nbEvaluations(long n) { p.nbEvaluations = n; return this; }
        public Builder certifie(boolean c) { p.certifie = c; return this; }
        public PrestataireProfile build() { return p; }
    }
}

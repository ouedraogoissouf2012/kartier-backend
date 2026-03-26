package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class Evaluation {

    private UUID id;
    private UUID demandeId;
    private UUID evaluateurId;
    private String evaluateurNom;
    private UUID evalueId;
    private int note;
    private String commentaire;
    private LocalDateTime createdAt;

    private Evaluation() {}

    public static Builder builder() { return new Builder(); }

    public UUID getId() { return id; }
    public UUID getDemandeId() { return demandeId; }
    public UUID getEvaluateurId() { return evaluateurId; }
    public String getEvaluateurNom() { return evaluateurNom; }
    public UUID getEvalueId() { return evalueId; }
    public int getNote() { return note; }
    public String getCommentaire() { return commentaire; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public static class Builder {
        private final Evaluation e = new Evaluation();
        public Builder id(UUID id) { e.id = id; return this; }
        public Builder demandeId(UUID id) { e.demandeId = id; return this; }
        public Builder evaluateurId(UUID id) { e.evaluateurId = id; return this; }
        public Builder evaluateurNom(String nom) { e.evaluateurNom = nom; return this; }
        public Builder evalueId(UUID id) { e.evalueId = id; return this; }
        public Builder note(int note) { e.note = note; return this; }
        public Builder commentaire(String c) { e.commentaire = c; return this; }
        public Builder createdAt(LocalDateTime t) { e.createdAt = t; return this; }
        public Evaluation build() { return e; }
    }
}

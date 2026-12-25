package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Note donnée par un participant d'une demande terminée à l'autre participant (#7, #25).
 *
 * <p>{@code revealedAt} est l'instant à partir duquel la note est visible de l'autre partie, du profil public et du
 * Trust Score : l'instant de la seconde note de la demande, ou au plus tard l'échéance de la revue (voir
 * {@link RevueDemande}). Il est connu dès la soumission ; avant cet instant, seul l'auteur voit sa note.
 */
public class Evaluation {

    private UUID id;
    private UUID demandeId;
    private UUID evaluateurId;
    private String evaluateurNom;
    private UUID evalueId;
    private int note;
    private String commentaire;
    private LocalDateTime createdAt;
    private LocalDateTime revealedAt;

    private Evaluation() {}

    public static Builder builder() { return new Builder(); }

    /** Builder pré-rempli avec une copie de tous les champs ({@code EvaluationTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .demandeId(demandeId)
            .evaluateurId(evaluateurId)
            .evaluateurNom(evaluateurNom)
            .evalueId(evalueId)
            .note(note)
            .commentaire(commentaire)
            .createdAt(createdAt)
            .revealedAt(revealedAt);
    }

    /** Visible de l'autre partie et du public à {@code instant} : révélée à cet instant ou avant. */
    public boolean estRevelee(LocalDateTime instant) {
        return revealedAt != null && !revealedAt.isAfter(instant);
    }

    public UUID getId() { return id; }
    public UUID getDemandeId() { return demandeId; }
    public UUID getEvaluateurId() { return evaluateurId; }
    public String getEvaluateurNom() { return evaluateurNom; }
    public UUID getEvalueId() { return evalueId; }
    public int getNote() { return note; }
    public String getCommentaire() { return commentaire; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getRevealedAt() { return revealedAt; }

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
        public Builder revealedAt(LocalDateTime t) { e.revealedAt = t; return this; }
        public Evaluation build() { return e; }
    }
}

package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class Conversation {

    private UUID id;
    private UUID demandeId;
    private UUID clientId;
    private String clientNom;
    private UUID prestataireId;
    private String prestataireNom;
    private Message dernierMessage;
    private LocalDateTime createdAt;

    private Conversation() {}

    public static Builder builder() { return new Builder(); }

    /** Seuls le client et le prestataire de la conversation peuvent la lire, y écrire ou l'écouter (#22). */
    public boolean participe(UUID userId) {
        return userId != null && (userId.equals(clientId) || userId.equals(prestataireId));
    }

    public UUID getId() { return id; }
    public UUID getDemandeId() { return demandeId; }
    public UUID getClientId() { return clientId; }
    public String getClientNom() { return clientNom; }
    public UUID getPrestataireId() { return prestataireId; }
    public String getPrestataireNom() { return prestataireNom; }
    public Message getDernierMessage() { return dernierMessage; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public static class Builder {
        private final Conversation c = new Conversation();
        public Builder id(UUID id) { c.id = id; return this; }
        public Builder demandeId(UUID id) { c.demandeId = id; return this; }
        public Builder clientId(UUID id) { c.clientId = id; return this; }
        public Builder clientNom(String nom) { c.clientNom = nom; return this; }
        public Builder prestataireId(UUID id) { c.prestataireId = id; return this; }
        public Builder prestataireNom(String nom) { c.prestataireNom = nom; return this; }
        public Builder dernierMessage(Message m) { c.dernierMessage = m; return this; }
        public Builder createdAt(LocalDateTime t) { c.createdAt = t; return this; }
        public Conversation build() { return c; }
    }
}

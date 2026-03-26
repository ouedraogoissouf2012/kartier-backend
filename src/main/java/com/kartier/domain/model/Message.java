package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class Message {

    private UUID id;
    private UUID conversationId;
    private UUID auteurId;
    private String auteurNom;
    private String contenu;
    private boolean lu;
    private LocalDateTime createdAt;

    private Message() {}

    public static Builder builder() { return new Builder(); }

    public UUID getId() { return id; }
    public UUID getConversationId() { return conversationId; }
    public UUID getAuteurId() { return auteurId; }
    public String getAuteurNom() { return auteurNom; }
    public String getContenu() { return contenu; }
    public boolean isLu() { return lu; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public static class Builder {
        private final Message m = new Message();
        public Builder id(UUID id) { m.id = id; return this; }
        public Builder conversationId(UUID id) { m.conversationId = id; return this; }
        public Builder auteurId(UUID id) { m.auteurId = id; return this; }
        public Builder auteurNom(String nom) { m.auteurNom = nom; return this; }
        public Builder contenu(String c) { m.contenu = c; return this; }
        public Builder lu(boolean lu) { m.lu = lu; return this; }
        public Builder createdAt(LocalDateTime t) { m.createdAt = t; return this; }
        public Message build() { return m; }
    }
}

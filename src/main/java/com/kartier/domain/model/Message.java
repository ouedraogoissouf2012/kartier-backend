package com.kartier.domain.model;

import com.kartier.domain.model.audio.ReferenceAudio;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Message d'une conversation : un texte, ou un message vocal (#12) qui ne référence son fichier que par la clé opaque
 * du stockage. Le type découle de la présence de l'audio : un message ne peut pas être les deux à la fois.
 */
public class Message {

    private UUID id;
    private UUID conversationId;
    private UUID auteurId;
    private String auteurNom;
    private String contenu;
    private ReferenceAudio audio;
    private boolean lu;
    private LocalDateTime createdAt;

    private Message() {}

    public static Builder builder() { return new Builder(); }

    /** Nouveau message texte, non lu, daté par l'horloge de l'application (à la microseconde, précision de la base). */
    public static Message texte(UUID conversationId, UUID auteurId, String auteurNom, String contenu, LocalDateTime envoyeLe) {
        return builder().conversationId(conversationId).auteurId(auteurId).auteurNom(auteurNom)
            .contenu(Objects.requireNonNull(contenu, "contenu")).lu(false).createdAt(horodatage(envoyeLe)).build();
    }

    /** Nouveau message vocal, non lu, sans texte, daté par l'horloge de l'application (à la microseconde). */
    public static Message vocal(UUID conversationId, UUID auteurId, String auteurNom, ReferenceAudio audio, LocalDateTime envoyeLe) {
        return builder().conversationId(conversationId).auteurId(auteurId).auteurNom(auteurNom)
            .audio(Objects.requireNonNull(audio, "audio")).lu(false).createdAt(horodatage(envoyeLe)).build();
    }

    private static LocalDateTime horodatage(LocalDateTime envoyeLe) {
        return Objects.requireNonNull(envoyeLe, "envoyeLe").truncatedTo(ChronoUnit.MICROS);
    }

    public TypeMessage getType() { return audio == null ? TypeMessage.TEXT : TypeMessage.AUDIO; }
    public boolean estVocal() { return audio != null; }

    public UUID getId() { return id; }
    public UUID getConversationId() { return conversationId; }
    public UUID getAuteurId() { return auteurId; }
    public String getAuteurNom() { return auteurNom; }
    /** Texte du message ; {@code null} pour un message vocal. */
    public String getContenu() { return contenu; }
    /** Fichier d'un message vocal ; {@code null} pour un texte. */
    public ReferenceAudio getAudio() { return audio; }
    public boolean isLu() { return lu; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public static class Builder {
        private final Message m = new Message();
        public Builder id(UUID id) { m.id = id; return this; }
        public Builder conversationId(UUID id) { m.conversationId = id; return this; }
        public Builder auteurId(UUID id) { m.auteurId = id; return this; }
        public Builder auteurNom(String nom) { m.auteurNom = nom; return this; }
        public Builder contenu(String c) { m.contenu = c; return this; }
        public Builder audio(ReferenceAudio a) { m.audio = a; return this; }
        public Builder lu(boolean lu) { m.lu = lu; return this; }
        public Builder createdAt(LocalDateTime t) { m.createdAt = t; return this; }

        /** @throws IllegalStateException si le message porte à la fois un texte et un audio */
        public Message build() {
            if (m.audio != null && m.contenu != null) {
                throw new IllegalStateException("Un message vocal ne porte pas de texte");
            }
            return m;
        }
    }
}

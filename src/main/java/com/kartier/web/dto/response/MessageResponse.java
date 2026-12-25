package com.kartier.web.dto.response;

import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

/**
 * Un message tel qu'un client le reçoit, en REST (historique, envoi, dernier message d'une conversation) comme en
 * STOMP ({@code /topic/conversation.{id}}).
 *
 * <p>Depuis #12 : {@code type} vaut {@code TEXT} ou {@code AUDIO} ; {@code audio} décrit l'enregistrement d'un
 * message vocal et vaut {@code null} pour un texte. Un client écrit avant les messages vocaux, qui ne lit que
 * {@code contenu}, continue de fonctionner : pour un message vocal, {@code contenu} porte un texte de repli lisible
 * (« Message vocal (0:12) ») au lieu de {@code null}. Pour un texte, rien ne change.
 */
public record MessageResponse(
    UUID id,
    UUID conversationId,
    UUID auteurId,
    String auteurNom,
    String contenu,
    boolean lu,
    LocalDateTime createdAt,
    TypeMessage type,
    AudioResponse audio
) {
    public static MessageResponse from(Message m) {
        boolean vocal = m.estVocal();
        return new MessageResponse(
            m.getId(), m.getConversationId(), m.getAuteurId(), m.getAuteurNom(),
            vocal ? texteDeRepli(m.getAudio().duree()) : m.getContenu(),
            m.isLu(), m.getCreatedAt(), m.getType(),
            vocal ? AudioResponse.from(m.getId(), m.getAudio()) : null);
    }

    /** « Message vocal (m:ss) », en secondes entières (au moins 1 s, comme l'afficherait un lecteur). */
    private static String texteDeRepli(Duration duree) {
        long secondes = Math.max(1, duree.toSeconds());
        return "Message vocal (" + secondes / 60 + ":" + String.format(Locale.ROOT, "%02d", secondes % 60) + ")";
    }
}

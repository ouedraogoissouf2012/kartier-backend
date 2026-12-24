package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationTest {

    private static final UUID DESTINATAIRE = UUID.randomUUID();

    @Test
    @DisplayName("une notification valide expose son destinataire, son titre et son message")
    void notificationValide() {
        Notification notification = new Notification(DESTINATAIRE, "Nouvelle demande", "Vous avez reçu une demande");

        assertThat(notification.destinataireId()).isEqualTo(DESTINATAIRE);
        assertThat(notification.titre()).isEqualTo("Nouvelle demande");
        assertThat(notification.message()).isEqualTo("Vous avez reçu une demande");
    }

    @Test
    @DisplayName("le destinataire est obligatoire")
    void destinataireObligatoire() {
        assertThatThrownBy(() -> new Notification(null, "Titre", "Message"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("destinataire");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    @DisplayName("le titre est obligatoire et non blanc")
    void titreObligatoire(String titre) {
        assertThatThrownBy(() -> new Notification(DESTINATAIRE, titre, "Message"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("titre");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n"})
    @DisplayName("le message est obligatoire et non blanc")
    void messageObligatoire(String message) {
        assertThatThrownBy(() -> new Notification(DESTINATAIRE, "Titre", message))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("message");
    }

    @Test
    @DisplayName("le titre accepte exactement la longueur maximale (150) et refuse au-delà")
    void longueurMaximaleDuTitre() {
        String auMaximum = "t".repeat(Notification.TITRE_LONGUEUR_MAX);

        assertThat(new Notification(DESTINATAIRE, auMaximum, "Message").titre()).hasSize(150);
        assertThatThrownBy(() -> new Notification(DESTINATAIRE, auMaximum + "t", "Message"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("titre");
    }

    @Test
    @DisplayName("le message accepte exactement la longueur maximale (500) et refuse au-delà")
    void longueurMaximaleDuMessage() {
        String auMaximum = "m".repeat(Notification.MESSAGE_LONGUEUR_MAX);

        assertThat(new Notification(DESTINATAIRE, "Titre", auMaximum).message()).hasSize(500);
        assertThatThrownBy(() -> new Notification(DESTINATAIRE, "Titre", auMaximum + "m"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("message");
    }
}

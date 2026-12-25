package com.kartier.web.websocket;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Destination STOMP du suivi d'une demande (#11) : {@code /topic/tracking.{demandeId}}, même convention que
 * {@code /topic/conversation.{id}} (#22). Une seule classe la construit (diffusion) et la reconnaît (liste blanche) :
 * ce que le serveur diffuse est exactement ce à quoi le client autorisé peut s'abonner.
 */
class DestinationSuiviTest {

    private static final UUID DEMANDE = UUID.fromString("0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6");

    @Test
    @DisplayName("destination diffusée : /topic/tracking. suivi de l'identifiant canonique (minuscules)")
    void destination() {
        assertThat(DestinationSuivi.de(DEMANDE)).isEqualTo("/topic/tracking.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6");
    }

    @Test
    @DisplayName("la destination diffusée est reconnue, et désigne la même demande")
    void allerRetour() {
        UUID demande = UUID.randomUUID();

        assertThat(DestinationSuivi.demandeSuivie(DestinationSuivi.de(demande))).contains(demande);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "/topic/tracking/0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6",
        "/topic/tracking.0F5E8A9C-1B2D-4C3E-8F70-A1B2C3D4E5F6",
        "/topic/tracking.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6.x",
        "/topic/tracking.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6\n",
        "/topic/conversation.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6",
        "/topic/tracking.*",
    })
    @DisplayName("toute autre chaîne n'est pas une destination de suivi")
    void nonReconnue(String destination) {
        assertThat(DestinationSuivi.demandeSuivie(destination)).isEmpty();
    }
}

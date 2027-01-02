package com.kartier.web.websocket;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Destination STOMP d'une consultation vidéo (#40). Ce que le serveur diffuse doit être exactement ce à quoi un
 * participant autorisé peut s'abonner : c'est cette classe qui le garantit, en construisant et en reconnaissant la
 * destination au même endroit.
 */
class DestinationVideoTest {

    private static final UUID SESSION = UUID.fromString("eeeeeeee-0000-0000-0000-00000000000e");

    @Test
    @DisplayName("la destination est /topic/video.{sessionId}")
    void forme() {
        assertThat(DestinationVideo.de(SESSION)).isEqualTo("/topic/video.eeeeeeee-0000-0000-0000-00000000000e");
    }

    /**
     * L'aller-retour est la propriété qui compte : une diffusion dont la destination ne serait pas reconnue par la
     * liste blanche n'atteindrait jamais personne, et le broker n'en dirait rien.
     */
    @Test
    @DisplayName("ce qui est diffusé est reconnu : aller-retour pour des identifiants quelconques")
    void allerRetour() {
        for (int i = 0; i < 50; i++) {
            UUID session = UUID.randomUUID();

            assertThat(DestinationVideo.sessionEcoutee(DestinationVideo.de(session)))
                .as("%s", session)
                .contains(session);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "/topic/video/eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e.extra",
        "/topic/video.EEEEEEEE-0000-0000-0000-00000000000E",
        "/topic/video.",
        "/topic/video",
        "/topic/video.*",
        "/topic/tracking.eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/conversation.eeeeeeee-0000-0000-0000-00000000000e",
        "",
    })
    @DisplayName("toute autre chaîne n'est pas une destination de consultation vidéo")
    void formesRefusees(String destination) {
        assertThat(DestinationVideo.sessionEcoutee(destination)).isEmpty();
    }

    /** Trois destinations distinctes : un abonné au chat ou au suivi ne reçoit pas les signaux d'un appel. */
    @Test
    @DisplayName("les destinations vidéo, chat et suivi ne se confondent pas")
    void destinationsDistinctes() {
        assertThat(DestinationVideo.sessionEcoutee(DestinationSuivi.de(SESSION))).isEmpty();
        assertThat(DestinationSuivi.demandeSuivie(DestinationVideo.de(SESSION))).isEmpty();
        assertThat(DestinationVideo.sessionEcoutee(DestinationsStomp.conversation(SESSION))).isEmpty();
    }
}

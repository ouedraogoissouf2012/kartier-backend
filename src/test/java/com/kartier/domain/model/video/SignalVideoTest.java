package com.kartier.domain.model.video;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Un signal de négociation WebRTC (#40). Le serveur ne le <em>comprend</em> pas : il le relaie. Ce qu'il vérifie,
 * c'est qu'il a un type connu et une taille bornée — un relais sans borne serait un canal de transfert entre deux
 * utilisateurs, ce qu'il n'est pas censé être.
 */
class SignalVideoTest {

    @ParameterizedTest
    @EnumSource(TypeSignal.class)
    @DisplayName("chaque type de signal a un libellé non vide")
    void chaqueTypeAUnLibelle(TypeSignal type) {
        assertThat(type.libelle()).isNotBlank();
    }

    @Test
    @DisplayName("un signal valide conserve son contenu tel quel : le serveur ne l'interprète pas")
    void contenuRelayeTelQuel() {
        String sdp = "v=0\r\no=- 42 2 IN IP4 127.0.0.1\r\n";

        SignalVideo signal = new SignalVideo(TypeSignal.OFFRE, sdp);

        assertThat(signal.type()).isEqualTo(TypeSignal.OFFRE);
        assertThat(signal.contenu()).isEqualTo(sdp);
    }

    @Test
    @DisplayName("un type absent est refusé")
    void typeObligatoire() {
        assertThatThrownBy(() -> new SignalVideo(null, "x")).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("un contenu vide ou absent est refusé : il n'y a rien à relayer")
    void contenuObligatoire() {
        assertThatThrownBy(() -> new SignalVideo(TypeSignal.OFFRE, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SignalVideo(TypeSignal.OFFRE, "   "))
            .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * La borne n'est pas une commodité : sans elle, deux utilisateurs pourraient se transmettre des mégaoctets par
     * le relais, que l'API diffuse ensuite par WebSocket à leurs frais et aux nôtres.
     */
    @Test
    @DisplayName("un contenu au-delà de la borne est refusé, la borne exacte est acceptée")
    void contenuBorne() {
        String aLaBorne = "v".repeat(SignalVideo.CONTENU_LONGUEUR_MAX);

        assertThat(new SignalVideo(TypeSignal.CANDIDAT, aLaBorne).contenu()).hasSize(SignalVideo.CONTENU_LONGUEUR_MAX);
        assertThatThrownBy(() -> new SignalVideo(TypeSignal.CANDIDAT, aLaBorne + "v"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("la borne laisse passer une offre SDP réaliste")
    void borneSuffisantePourUneOffreSdp() {
        // Une offre SDP d'un appel audio-vidéo avec quelques candidats tient dans quelques kilooctets.
        assertThat(SignalVideo.CONTENU_LONGUEUR_MAX).isGreaterThanOrEqualTo(8_000);
    }
}

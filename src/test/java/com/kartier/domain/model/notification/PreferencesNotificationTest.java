package com.kartier.domain.model.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Préférences de canaux d'un utilisateur (#39). Ce sont les <em>refus</em> qui sont conservés, et non les
 * acceptations : un utilisateur qui n'a jamais rien réglé accepte tout, et un canal ajouté plus tard est accepté sans
 * qu'il ait à revenir dans ses réglages.
 */
class PreferencesNotificationTest {

    private static final UUID UTILISATEUR = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    @DisplayName("par defaut, tous les canaux sont acceptes")
    void parDefautToutEstAccepte() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR);

        assertThat(preferences.refuses()).isEmpty();
        for (CanalNotification canal : CanalNotification.values()) {
            assertThat(preferences.accepte(canal)).as("%s", canal).isTrue();
        }
    }

    @Test
    @DisplayName("un canal refuse n'est plus accepte, les autres le restent")
    void refuserUnCanal() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false);

        assertThat(preferences.accepte(CanalNotification.SMS)).isFalse();
        assertThat(preferences.accepte(CanalNotification.PUSH)).isTrue();
        assertThat(preferences.accepte(CanalNotification.WHATSAPP)).isTrue();
    }

    @Test
    @DisplayName("un canal refuse puis reaccepte redevient accepte")
    void reaccepterUnCanal() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false)
            .avec(CanalNotification.SMS, true);

        assertThat(preferences.accepte(CanalNotification.SMS)).isTrue();
        assertThat(preferences.refuses()).isEmpty();
    }

    /**
     * La boîte de réception n'est pas un canal d'envoi : c'est là que l'utilisateur retrouve ses notifications. La
     * refuser reviendrait à lui faire perdre des messages qu'aucun autre canal ne remplace.
     */
    @Test
    @DisplayName("la boite de reception ne se refuse pas")
    void laBoiteDeReceptionNeSeRefusePas() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR);

        assertThatThrownBy(() -> preferences.avec(CanalNotification.IN_APP, false))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un refus de la boite de reception enregistre par erreur est ignore a la relecture")
    void refusDeLaBoiteIgnoreALaRelecture() {
        PreferencesNotification preferences = new PreferencesNotification(UTILISATEUR,
            EnumSet.of(CanalNotification.IN_APP, CanalNotification.SMS));

        assertThat(preferences.accepte(CanalNotification.IN_APP)).isTrue();
        assertThat(preferences.accepte(CanalNotification.SMS)).isFalse();
    }

    @Test
    @DisplayName("tous les canaux facultatifs peuvent etre refuses en meme temps")
    void touteLEscaladeRefusee() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.PUSH, false)
            .avec(CanalNotification.SMS, false)
            .avec(CanalNotification.WHATSAPP, false);

        assertThat(preferences.refuses()).containsExactlyInAnyOrder(
            CanalNotification.PUSH, CanalNotification.SMS, CanalNotification.WHATSAPP);
        assertThat(preferences.accepte(CanalNotification.IN_APP)).as("la boite reste").isTrue();
    }

    @Test
    @DisplayName("les refus ne se modifient pas depuis l'exterieur")
    void refusImmuables() {
        PreferencesNotification preferences = PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false);

        assertThatThrownBy(() -> preferences.refuses().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}

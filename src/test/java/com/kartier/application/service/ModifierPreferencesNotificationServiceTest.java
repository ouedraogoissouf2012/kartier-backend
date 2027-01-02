package com.kartier.application.service;

import com.kartier.application.fake.InMemoryPreferencesNotification;
import com.kartier.application.port.in.ModifierPreferencesNotificationUseCase.Command;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Écriture des préférences de canaux (#39). Seuls les canaux cités changent : un client qui n'en connaît pas encore
 * un ne l'écrase pas, et un canal ajouté plus tard reste accepté.
 */
class ModifierPreferencesNotificationServiceTest {

    private static final UUID UTILISATEUR = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private InMemoryPreferencesNotification preferences;
    private ModifierPreferencesNotificationService service;

    @BeforeEach
    void setUp() {
        preferences = new InMemoryPreferencesNotification();
        service = new ModifierPreferencesNotificationService(preferences);
    }

    private static Map<CanalNotification, Boolean> reglages(Object... paires) {
        Map<CanalNotification, Boolean> reglages = new LinkedHashMap<>();
        for (int i = 0; i < paires.length; i += 2) {
            reglages.put((CanalNotification) paires[i], (Boolean) paires[i + 1]);
        }
        return reglages;
    }

    @Test
    @DisplayName("refuser un canal : il est enregistre comme refuse")
    void refuserUnCanal() {
        PreferencesNotification apres = service.execute(
            new Command(UTILISATEUR, reglages(CanalNotification.SMS, false)));

        assertThat(apres.accepte(CanalNotification.SMS)).isFalse();
        assertThat(preferences.findByUtilisateurId(UTILISATEUR)).get()
            .extracting(PreferencesNotification::refuses)
            .isEqualTo(apres.refuses());
    }

    @Test
    @DisplayName("un canal non cite garde son reglage")
    void canalNonCiteInchange() {
        preferences.existe(PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.WHATSAPP, false));

        PreferencesNotification apres = service.execute(
            new Command(UTILISATEUR, reglages(CanalNotification.SMS, false)));

        assertThat(apres.accepte(CanalNotification.WHATSAPP)).as("non cite, donc inchange").isFalse();
        assertThat(apres.accepte(CanalNotification.SMS)).isFalse();
        assertThat(apres.accepte(CanalNotification.PUSH)).isTrue();
    }

    @Test
    @DisplayName("reaccepter un canal efface son refus")
    void reaccepterUnCanal() {
        preferences.existe(PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false));

        PreferencesNotification apres = service.execute(
            new Command(UTILISATEUR, reglages(CanalNotification.SMS, true)));

        assertThat(apres.refuses()).isEmpty();
        assertThat(preferences.findByUtilisateurId(UTILISATEUR))
            .as("plus aucun refus : l'adapter reel ne garde pas de ligne")
            .isEmpty();
    }

    @Test
    @DisplayName("plusieurs canaux en un appel")
    void plusieursCanaux() {
        PreferencesNotification apres = service.execute(new Command(UTILISATEUR, reglages(
            CanalNotification.PUSH, false, CanalNotification.SMS, false, CanalNotification.WHATSAPP, true)));

        assertThat(apres.refuses()).containsExactlyInAnyOrder(CanalNotification.PUSH, CanalNotification.SMS);
    }

    @Test
    @DisplayName("aucun reglage cite : rien ne change")
    void aucunReglage() {
        preferences.existe(PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false));

        PreferencesNotification apres = service.execute(new Command(UTILISATEUR, Map.of()));

        assertThat(apres.refuses()).containsExactly(CanalNotification.SMS);
    }

    @Test
    @DisplayName("refuser la boite de reception est arrete par le domaine, et rien n'est enregistre")
    void refuserLaBoiteDeReception() {
        assertThatThrownBy(() -> service.execute(
            new Command(UTILISATEUR, reglages(CanalNotification.IN_APP, false))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(preferences.findByUtilisateurId(UTILISATEUR)).isEmpty();
    }
}

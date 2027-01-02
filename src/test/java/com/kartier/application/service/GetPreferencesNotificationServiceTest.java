package com.kartier.application.service;

import com.kartier.application.fake.InMemoryPreferencesNotification;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Lecture des préférences de canaux (#39) : l'absence de réglage est un réglage, pas une absence de réponse. */
class GetPreferencesNotificationServiceTest {

    private static final UUID UTILISATEUR = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private InMemoryPreferencesNotification preferences;
    private GetPreferencesNotificationService service;

    @BeforeEach
    void setUp() {
        preferences = new InMemoryPreferencesNotification();
        service = new GetPreferencesNotificationService(preferences);
    }

    @Test
    @DisplayName("sans reglage enregistre : tous les canaux acceptes")
    void sansReglage() {
        PreferencesNotification lues = service.execute(UTILISATEUR);

        assertThat(lues.utilisateurId()).isEqualTo(UTILISATEUR);
        assertThat(lues.refuses()).isEmpty();
        for (CanalNotification canal : CanalNotification.values()) {
            assertThat(lues.accepte(canal)).as("%s", canal).isTrue();
        }
    }

    @Test
    @DisplayName("avec des refus enregistres : ils sont rendus tels quels")
    void avecDesRefus() {
        preferences.existe(PreferencesNotification.parDefaut(UTILISATEUR)
            .avec(CanalNotification.SMS, false)
            .avec(CanalNotification.WHATSAPP, false));

        PreferencesNotification lues = service.execute(UTILISATEUR);

        assertThat(lues.accepte(CanalNotification.PUSH)).isTrue();
        assertThat(lues.accepte(CanalNotification.SMS)).isFalse();
        assertThat(lues.accepte(CanalNotification.WHATSAPP)).isFalse();
        assertThat(lues.accepte(CanalNotification.IN_APP)).isTrue();
    }

    @Test
    @DisplayName("les reglages d'un autre utilisateur ne fuient pas")
    void cloisonnement() {
        preferences.existe(PreferencesNotification.parDefaut(UUID.randomUUID())
            .avec(CanalNotification.SMS, false));

        assertThat(service.execute(UTILISATEUR).refuses()).isEmpty();
    }
}

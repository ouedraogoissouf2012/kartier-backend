package com.kartier.web.controller;

import com.kartier.application.port.in.CountNotificationsNonLuesUseCase;
import com.kartier.application.port.in.GetNotificationsRecuesUseCase;
import com.kartier.application.port.in.GetPreferencesNotificationUseCase;
import com.kartier.application.port.in.MarkNotificationsLuesUseCase;
import com.kartier.application.port.in.ModifierPreferencesNotificationUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des préférences de canaux (#39), avec la vraie configuration de sécurité. L'identité vient toujours du
 * jeton : aucune route ne porte d'identifiant d'utilisateur, donc personne ne règle les préférences d'un autre.
 */
@WebMvcTest(controllers = NotificationController.class)
@Import(SecurityConfig.class)
class NotificationControllerTest {

    private static final String UTILISATEUR = "bbbbbbbb-0000-0000-0000-000000000002";
    private static final UUID MOI = UUID.fromString(UTILISATEUR);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetNotificationsRecuesUseCase getNotificationsRecuesUseCase;

    @MockBean
    private CountNotificationsNonLuesUseCase countNotificationsNonLuesUseCase;

    @MockBean
    private MarkNotificationsLuesUseCase markNotificationsLuesUseCase;

    @MockBean
    private GetPreferencesNotificationUseCase getPreferencesNotificationUseCase;

    @MockBean
    private ModifierPreferencesNotificationUseCase modifierPreferencesNotificationUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("GET /api/v1/notifications/preferences")
    class Lire {

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("tous les canaux sont rendus, avec leur libelle, leur etat et leur delai")
        void tousLesCanaux() throws Exception {
            when(getPreferencesNotificationUseCase.execute(any()))
                .thenReturn(PreferencesNotification.parDefaut(MOI).avec(CanalNotification.SMS, false));

            mvc.perform(get("/api/v1/notifications/preferences"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canaux.length()").value(CanalNotification.values().length))
                .andExpect(jsonPath("$.canaux[?(@.canal == 'SMS')].accepte").value(false))
                .andExpect(jsonPath("$.canaux[?(@.canal == 'PUSH')].accepte").value(true))
                .andExpect(jsonPath("$.canaux[?(@.canal == 'SMS')].delaiMinutes")
                    .value((int) CanalNotification.SMS.delaiApresCreation().toMinutes()))
                .andExpect(jsonPath("$.canaux[?(@.canal == 'IN_APP')].modifiable")
                    .value(false))
                .andExpect(jsonPath("$.canaux[?(@.canal == 'IN_APP')].accepte").value(true));

            verify(getPreferencesNotificationUseCase).execute(MOI);
        }

        @Test
        @DisplayName("sans jeton : refuse, use case jamais appele")
        void sansJeton() throws Exception {
            mvc.perform(get("/api/v1/notifications/preferences")).andExpect(status().isForbidden());

            verifyNoInteractions(getPreferencesNotificationUseCase);
        }
    }

    @Nested
    @DisplayName("PUT /api/v1/notifications/preferences")
    class Modifier {

        private ResultActions modifier(String corps) throws Exception {
            return mvc.perform(put("/api/v1/notifications/preferences")
                .contentType(MediaType.APPLICATION_JSON).content(corps));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("les canaux cites sont transmis, l'utilisateur vient du jeton")
        void canauxCites() throws Exception {
            when(modifierPreferencesNotificationUseCase.execute(any()))
                .thenReturn(PreferencesNotification.parDefaut(MOI).avec(CanalNotification.SMS, false));

            modifier("{\"sms\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canaux[?(@.canal == 'SMS')].accepte").value(false));

            verify(modifierPreferencesNotificationUseCase).execute(new ModifierPreferencesNotificationUseCase.Command(
                MOI, Map.of(CanalNotification.SMS, false)));
        }

        /**
         * Un canal absent du corps n'est pas transmis : c'est ce qui permet à un client ancien de ne pas écraser un
         * canal qu'il ne connaît pas encore.
         */
        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("un canal absent du corps n'est pas transmis au use case")
        void canalAbsentNonTransmis() throws Exception {
            when(modifierPreferencesNotificationUseCase.execute(any()))
                .thenReturn(PreferencesNotification.parDefaut(MOI));

            modifier("{\"push\": true}").andExpect(status().isOk());

            verify(modifierPreferencesNotificationUseCase).execute(new ModifierPreferencesNotificationUseCase.Command(
                MOI, Map.of(CanalNotification.PUSH, true)));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("corps vide : aucun reglage transmis, et rien ne change")
        void corpsVide() throws Exception {
            when(modifierPreferencesNotificationUseCase.execute(any()))
                .thenReturn(PreferencesNotification.parDefaut(MOI));

            modifier("{}").andExpect(status().isOk());

            verify(modifierPreferencesNotificationUseCase).execute(new ModifierPreferencesNotificationUseCase.Command(
                MOI, Map.of()));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("la boite de reception n'est pas un reglage accepte par l'API")
        void boiteDeReceptionAbsenteDuContrat() throws Exception {
            when(modifierPreferencesNotificationUseCase.execute(any()))
                .thenReturn(PreferencesNotification.parDefaut(MOI));

            // « inApp » n'existe pas dans le corps : le champ est ignoré, aucun réglage n'est transmis.
            modifier("{\"inApp\": false}").andExpect(status().isOk());

            verify(modifierPreferencesNotificationUseCase).execute(new ModifierPreferencesNotificationUseCase.Command(
                MOI, Map.of()));
        }

        @Test
        @DisplayName("sans jeton : refuse, use case jamais appele")
        void sansJeton() throws Exception {
            modifier("{\"sms\": false}").andExpect(status().isForbidden());

            verifyNoInteractions(modifierPreferencesNotificationUseCase);
        }
    }
}

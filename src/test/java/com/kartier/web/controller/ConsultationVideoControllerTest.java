package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSessionsVideoUseCase;
import com.kartier.application.port.in.OuvrirSessionVideoUseCase;
import com.kartier.application.port.in.RepondreSessionVideoUseCase;
import com.kartier.application.port.in.TerminerSessionVideoUseCase;
import com.kartier.application.port.in.TransmettreSignalVideoUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.exception.ReponseSessionVideoInvalideException;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.domain.model.video.TypeSignal;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP de la consultation vidéo (#40), avec la vraie configuration de sécurité : l'acteur vient toujours du
 * jeton, la destination STOMP est donnée par le serveur, les refus du domaine deviennent 400, 403 ou 409, et aucun
 * contenu de signal ne ressort jamais d'une réponse.
 */
@WebMvcTest(controllers = ConsultationVideoController.class)
@Import(SecurityConfig.class)
class ConsultationVideoControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID USER = UUID.fromString(UTILISATEUR);
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID SESSION = UUID.fromString("11111111-0000-0000-0000-000000000011");
    private static final UUID AUTRE = UUID.fromString("99999999-0000-0000-0000-000000000009");
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private OuvrirSessionVideoUseCase ouvrirSessionVideo;

    @MockBean
    private RepondreSessionVideoUseCase repondreSessionVideo;

    @MockBean
    private TerminerSessionVideoUseCase terminerSessionVideo;

    @MockBean
    private TransmettreSignalVideoUseCase transmettreSignalVideo;

    @MockBean
    private ConsulterSessionsVideoUseCase consulterSessionsVideo;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    private static SessionVideo session(StatutSessionVideo statut) {
        return SessionVideo.builder().id(SESSION).demandeId(DEMANDE).initiateurId(USER).destinataireId(AUTRE)
            .statut(statut).proposeeLe(T0)
            .rejointeLe(statut == StatutSessionVideo.PROPOSEE || statut == StatutSessionVideo.REFUSEE
                ? null : T0.plusSeconds(20))
            .closeLe(statut.estClos() ? T0.plusMinutes(9) : null)
            .build();
    }

    @Nested
    @DisplayName("ouverture")
    class Ouverture {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("201, l'acteur vient du jeton, et la réponse porte la destination STOMP")
        void ouvre() throws Exception {
            when(ouvrirSessionVideo.execute(any())).thenReturn(session(StatutSessionVideo.PROPOSEE));

            mvc.perform(post("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(SESSION.toString()))
                .andExpect(jsonPath("$.statut").value("PROPOSEE"))
                .andExpect(jsonPath("$.destination").value("/topic/video." + SESSION))
                .andExpect(jsonPath("$.dureeSecondes").doesNotExist());

            ArgumentCaptor<OuvrirSessionVideoUseCase.Command> commande =
                ArgumentCaptor.forClass(OuvrirSessionVideoUseCase.Command.class);
            verify(ouvrirSessionVideo).execute(commande.capture());
            assertThat(commande.getValue().demandeId()).isEqualTo(DEMANDE);
            assertThat(commande.getValue().userId()).as("jamais une valeur du corps").isEqualTo(USER);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un tiers reçoit 403")
        void tiersRefuse() throws Exception {
            doThrow(AccesSessionVideoRefuseException.reserveeAuxParticipantsDeLaDemande())
                .when(ouvrirSessionVideo).execute(any());

            mvc.perform(post("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isForbidden());
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une demande close reçoit 409 avec son code de refus")
        void demandeCloseRefusee() throws Exception {
            doThrow(ConflitSessionVideoException.demandeClose(StatutDemande.TERMINEE))
                .when(ouvrirSessionVideo).execute(any());

            mvc.perform(post("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEMANDE_CLOSE_POUR_CONSULTATION"));
        }

        @Test
        @DisplayName("sans jeton : refusé, et aucun use case n'est appelé")
        void sansJeton() throws Exception {
            mvc.perform(post("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isForbidden());

            verifyNoInteractions(ouvrirSessionVideo);
        }
    }

    @Nested
    @DisplayName("réponse du destinataire")
    class Reponse {

        @ParameterizedTest
        @ValueSource(strings = {"REJOINDRE", "DECLINER"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("rejoindre et décliner sont les deux seules réponses acceptées")
        void repond(String reponse) throws Exception {
            StatutSessionVideo attendu = "REJOINDRE".equals(reponse)
                ? StatutSessionVideo.EN_COURS : StatutSessionVideo.REFUSEE;
            when(repondreSessionVideo.execute(any())).thenReturn(session(attendu));

            mvc.perform(put("/api/v1/consultations-video/{id}", SESSION)
                    .contentType(MediaType.APPLICATION_JSON).content("\"" + reponse + "\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value(attendu.name()));

            ArgumentCaptor<RepondreSessionVideoUseCase.Command> commande =
                ArgumentCaptor.forClass(RepondreSessionVideoUseCase.Command.class);
            verify(repondreSessionVideo).execute(commande.capture());
            assertThat(commande.getValue().cible()).isEqualTo(attendu);
            assertThat(commande.getValue().userId()).isEqualTo(USER);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"EN_COURS\"", "\"PROPOSEE\"", "\"TERMINEE\"", "\"ACCEPTER\"", "\"rejoindre\"", "42"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("toute autre valeur est refusée en 400, sans atteindre le use case")
        void reponseInconnue(String corps) throws Exception {
            mvc.perform(put("/api/v1/consultations-video/{id}", SESSION)
                    .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(repondreSessionVideo);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un refus du domaine sur la cible devient 400")
        void cibleRefuseeParLeDomaine() throws Exception {
            doThrow(ReponseSessionVideoInvalideException.cibleAttendue())
                .when(repondreSessionVideo).execute(any());

            mvc.perform(put("/api/v1/consultations-video/{id}", SESSION)
                    .contentType(MediaType.APPLICATION_JSON).content("\"REJOINDRE\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPONSE_SESSION_VIDEO_INVALIDE"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une proposition expirée devient 409")
        void propositionExpiree() throws Exception {
            doThrow(ConflitSessionVideoException.expiree(SessionVideo.DELAI_DE_REPONSE))
                .when(repondreSessionVideo).execute(any());

            mvc.perform(put("/api/v1/consultations-video/{id}", SESSION)
                    .contentType(MediaType.APPLICATION_JSON).content("\"REJOINDRE\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_VIDEO_EXPIREE"));
        }
    }

    @Nested
    @DisplayName("fin")
    class Fin {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("DELETE termine la session et la réponse porte sa durée en secondes")
        void termine() throws Exception {
            when(terminerSessionVideo.execute(any())).thenReturn(session(StatutSessionVideo.TERMINEE));

            mvc.perform(delete("/api/v1/consultations-video/{id}", SESSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.dureeSecondes").value(8L * 60 + 40));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une session inaccessible reçoit 403")
        void sessionInaccessible() throws Exception {
            doThrow(AccesSessionVideoRefuseException.sessionInaccessible())
                .when(terminerSessionVideo).execute(any());

            mvc.perform(delete("/api/v1/consultations-video/{id}", SESSION))
                .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("signaux")
    class Signaux {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("202, le contenu passe tel quel au use case et ne revient pas dans la réponse")
        void transmet() throws Exception {
            String sdp = "v=0\r\no=- 42 2 IN IP4 127.0.0.1\r\n";

            mvc.perform(post("/api/v1/consultations-video/{id}/signaux", SESSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"OFFRE\",\"contenu\":" + jsonTexte(sdp) + "}"))
                .andExpect(status().isAccepted())
                .andExpect(content -> assertThat(content.getResponse().getContentAsString()).isEmpty());

            ArgumentCaptor<TransmettreSignalVideoUseCase.Command> commande =
                ArgumentCaptor.forClass(TransmettreSignalVideoUseCase.Command.class);
            verify(transmettreSignalVideo).execute(commande.capture());
            assertThat(commande.getValue().signal()).isEqualTo(new SignalVideo(TypeSignal.OFFRE, sdp));
            assertThat(commande.getValue().emetteurId()).isEqualTo(USER);
            assertThat(commande.getValue().sessionId()).isEqualTo(SESSION);
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "{\"type\":\"OFFRE\"}",
            "{\"type\":\"OFFRE\",\"contenu\":\"\"}",
            "{\"type\":\"OFFRE\",\"contenu\":\"   \"}",
            "{\"contenu\":\"v=0\"}",
            "{\"type\":\"RACCROCHER\",\"contenu\":\"v=0\"}",
        })
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un signal sans type ou sans contenu est refusé en 400, sans atteindre le use case")
        void signalInvalide(String corps) throws Exception {
            mvc.perform(post("/api/v1/consultations-video/{id}/signaux", SESSION)
                    .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(transmettreSignalVideo);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un contenu au-delà de la borne est refusé en 400 : le relais n'est pas un canal de transfert")
        void contenuTropLong() throws Exception {
            String trop = "v".repeat(SignalVideo.CONTENU_LONGUEUR_MAX + 1);

            mvc.perform(post("/api/v1/consultations-video/{id}/signaux", SESSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"CANDIDAT\",\"contenu\":\"" + trop + "\"}"))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(transmettreSignalVideo);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une session close refuse le signal en 409")
        void sessionClose() throws Exception {
            doThrow(ConflitSessionVideoException.sessionClose(StatutSessionVideo.TERMINEE))
                .when(transmettreSignalVideo).execute(any());

            mvc.perform(post("/api/v1/consultations-video/{id}/signaux", SESSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"CANDIDAT\",\"contenu\":\"candidate:1 1 UDP\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_VIDEO_CLOSE"));
        }
    }

    @Nested
    @DisplayName("journal")
    class Journal {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("le journal rend les sessions avec leur issue et leur durée, sans aucun contenu de signal")
        void journal() throws Exception {
            when(consulterSessionsVideo.execute(any()))
                .thenReturn(List.of(session(StatutSessionVideo.TERMINEE), session(StatutSessionVideo.REFUSEE)));

            mvc.perform(get("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$[0].dureeSecondes").value(8L * 60 + 40))
                .andExpect(jsonPath("$[1].statut").value("REFUSEE"))
                .andExpect(jsonPath("$[1].dureeSecondes").doesNotExist())
                .andExpect(content -> assertThat(content.getResponse().getContentAsString())
                    .as("aucun champ ne porte un signal")
                    .doesNotContain("contenu").doesNotContain("signal"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un tiers ne lit pas le journal : 403")
        void tiersRefuse() throws Exception {
            doThrow(AccesSessionVideoRefuseException.reserveeAuxParticipantsDeLaDemande())
                .when(consulterSessionsVideo).execute(any());

            mvc.perform(get("/api/v1/demandes/{id}/consultations-video", DEMANDE))
                .andExpect(status().isForbidden());
        }
    }

    private static String jsonTexte(String valeur) {
        return "\"" + valeur.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\r", "\\r").replace("\n", "\\n") + "\"";
    }
}

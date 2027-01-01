package com.kartier.web.controller;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.port.in.EcouterMessageVocalUseCase;
import com.kartier.application.port.in.EnvoyerMessageVocalUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.exception.AccesMessageRefuseException;
import com.kartier.domain.exception.MessageVocalIntrouvableException;
import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des messages vocaux (#12), avec la vraie configuration de sécurité : l'identité vient du jeton ; le
 * use case ne reçoit que les octets du fichier (ni son nom, ni le type ni la durée annoncés) ; la diffusion temps réel
 * suit l'enregistrement et n'a jamais lieu en cas de refus ; l'écoute renvoie un flux avec le type réel, sans cache,
 * et sert les requêtes {@code Range} (206) qu'un lecteur émet pour avancer dans l'enregistrement.
 */
@WebMvcTest(controllers = MessageVocalController.class)
@Import(SecurityConfig.class)
class MessageVocalControllerTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final UUID LECTEUR = UUID.fromString(UTILISATEUR);
    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID MESSAGE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private EnvoyerMessageVocalUseCase envoyerMessageVocal;

    @MockBean
    private EcouterMessageVocalUseCase ecouterMessageVocal;

    @MockBean
    private SimpMessagingTemplate messagingTemplate;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("POST /api/v1/messages/audio")
    class Envoyer {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("201 : message AUDIO avec texte de repli, durée mesurée, chemin d'écoute ; jamais la clé du fichier")
        void envoi() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenReturn(vocal());

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(12))))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/messages/audio/" + MESSAGE))
                .andExpect(jsonPath("$.id").value(MESSAGE.toString()))
                .andExpect(jsonPath("$.conversationId").value(CONVERSATION.toString()))
                .andExpect(jsonPath("$.auteurId").value(UTILISATEUR))
                .andExpect(jsonPath("$.type").value("AUDIO"))
                .andExpect(jsonPath("$.contenu").value("Message vocal (0:12)"))
                .andExpect(jsonPath("$.lu").value(false))
                .andExpect(jsonPath("$.createdAt").value("2026-12-25T10:15:30.123456"))
                .andExpect(jsonPath("$.audio.dureeMs").value(12_340))
                .andExpect(jsonPath("$.audio.format").value("OGG"))
                .andExpect(jsonPath("$.audio.typeMime").value("audio/ogg"))
                .andExpect(jsonPath("$.audio.url").value("/api/v1/messages/audio/" + MESSAGE))
                .andExpect(content().string(not(containsString(CLE))));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("le use case reçoit l'utilisateur du jeton et les octets exacts ; nom, type et durée annoncés sont ignorés")
        void seulsLesOctetsSontTransmis() throws Exception {
            byte[] executableDeguise = MessagesVocaux.executable();
            when(envoyerMessageVocal.execute(any())).thenReturn(vocal());

            envoyer(fichier("audio", "../../photo.png", "image/png", executableDeguise), "dureeMs", "1000")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.audio.dureeMs").value(12_340));

            ArgumentCaptor<EnvoyerMessageVocalUseCase.Command> commande = ArgumentCaptor.forClass(EnvoyerMessageVocalUseCase.Command.class);
            verify(envoyerMessageVocal).execute(commande.capture());
            assertThat(commande.getValue().conversationId()).isEqualTo(CONVERSATION);
            assertThat(commande.getValue().auteurId()).isEqualTo(LECTEUR);
            assertThat(commande.getValue().contenu()).isEqualTo(executableDeguise);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("diffusion sur le topic de la conversation, du même contenu que la réponse, APRÈS l'enregistrement")
        void diffusionApresEnregistrement() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenReturn(vocal());

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(1))))
                .andExpect(status().isCreated());

            InOrder ordre = inOrder(envoyerMessageVocal, messagingTemplate);
            ordre.verify(envoyerMessageVocal).execute(any());
            ArgumentCaptor<Object> diffuse = ArgumentCaptor.forClass(Object.class);
            ordre.verify(messagingTemplate).convertAndSend(eq("/topic/conversation." + CONVERSATION), diffuse.capture());
            assertThat(diffuse.getValue()).isEqualTo(com.kartier.web.dto.response.MessageResponse.from(vocal()));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("conversation d'autrui : 403 et AUCUNE diffusion")
        void conversationDAutrui() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenThrow(new AccesConversationRefuseException());

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(1))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Conversation inaccessible"));

            verifyNoInteractions(messagingTemplate);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("fichier refusé par le domaine (format, durée, vide) : 400 avec son message, aucune diffusion")
        void fichierRefuse() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenThrow(MessageVocalInvalideException.formatNonAccepte());

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", MessagesVocaux.executable()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message")
                    .value("Format non accepté : le message vocal doit être un fichier M4A (AAC), Ogg (Opus) ou MP3"));

            verifyNoInteractions(messagingTemplate);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("trop volumineux selon le domaine : 413")
        void tropVolumineuxSelonLeDomaine() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenThrow(new MessageVocalTropVolumineuxException());

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(1))))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.message").value("Le message vocal dépasse la taille maximale de 2 Mo"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("partie de plus de 2 Mio : 413 sans même appeler le use case ; 2 Mio exactement : transmis")
        void partieTropVolumineuse() throws Exception {
            when(envoyerMessageVocal.execute(any())).thenReturn(vocal());
            byte[] deuxMio = new byte[(int) EnregistrementVocal.TAILLE_MAX_OCTETS];

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", Arrays.copyOf(deuxMio, deuxMio.length + 1)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("Le message vocal dépasse la taille maximale de 2 Mo"));
            verifyNoInteractions(envoyerMessageVocal, messagingTemplate);

            envoyer(fichier("audio", "voix.ogg", "audio/ogg", deuxMio)).andExpect(status().isCreated());
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("partie « audio » absente : 400 ; conversationId absent ou invalide : 400 ; jamais d'appel au use case")
        void requeteIncomplete() throws Exception {
            envoyer(fichier("fichier", "voix.ogg", "audio/ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Partie « audio » manquante dans le formulaire multipart"));
            mvc.perform(multipart("/api/v1/messages/audio").file(fichier("audio", "voix.ogg", "audio/ogg", new byte[]{1})))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Paramètre « conversationId » manquant"));
            mvc.perform(multipart("/api/v1/messages/audio").file(fichier("audio", "voix.ogg", "audio/ogg", new byte[]{1}))
                    .param("conversationId", "pas-un-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Valeur invalide pour « conversationId »"));

            verifyNoInteractions(envoyerMessageVocal, messagingTemplate);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("requête qui n'est pas multipart : 415")
        void pasMultipart() throws Exception {
            mvc.perform(post("/api/v1/messages/audio").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());

            verifyNoInteractions(envoyerMessageVocal);
        }

        private ResultActions envoyer(MockMultipartFile fichier, String... champsEnPlus) throws Exception {
            MockMultipartHttpServletRequestBuilder requete = multipart("/api/v1/messages/audio").file(fichier);
            requete.param("conversationId", CONVERSATION.toString());
            for (int i = 0; i + 1 < champsEnPlus.length; i += 2) {
                requete.param(champsEnPlus[i], champsEnPlus[i + 1]);
            }
            return mvc.perform(requete);
        }
    }

    @Nested
    @DisplayName("GET /api/v1/messages/audio/{id}")
    class Ecouter {

        private final byte[] contenu = MessagesVocaux.m4a(Duration.ofSeconds(4));

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("200 : octets exacts, type réel, longueur, nosniff, aucun cache, lecture en ligne, plages acceptées")
        void ecoute() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenReturn(EnregistrementVocal.relu(contenu, FormatAudio.M4A, Duration.ofSeconds(4)));

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE))
                .andExpect(status().isOk())
                .andExpect(content().contentType("audio/mp4"))
                .andExpect(content().bytes(contenu))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, contenu.length))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"))
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                    "inline; filename=\"message-vocal-" + MESSAGE + ".m4a\""));

            verify(ecouterMessageVocal).execute(new EcouterMessageVocalUseCase.Query(MESSAGE, LECTEUR));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("Range « bytes=10-29 » : 206, Content-Range, exactement ces 20 octets, même type et mêmes en-têtes")
        void plage() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenReturn(EnregistrementVocal.relu(contenu, FormatAudio.M4A, Duration.ofSeconds(4)));

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE).header(HttpHeaders.RANGE, "bytes=10-29"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 10-29/" + contenu.length))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, 20))
                .andExpect(content().contentType("audio/mp4"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(Arrays.copyOfRange(contenu, 10, 30)));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("Range de fin « bytes=-16 » et ouverte « bytes=N- » : les octets demandés")
        void plagesDeFinEtOuvertes() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenReturn(EnregistrementVocal.relu(contenu, FormatAudio.M4A, Duration.ofSeconds(4)));
            int n = contenu.length;

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE).header(HttpHeaders.RANGE, "bytes=-16"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes " + (n - 16) + "-" + (n - 1) + "/" + n))
                .andExpect(content().bytes(Arrays.copyOfRange(contenu, n - 16, n)));
            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE).header(HttpHeaders.RANGE, "bytes=" + (n - 5) + "-"))
                .andExpect(status().isPartialContent())
                .andExpect(content().bytes(Arrays.copyOfRange(contenu, n - 5, n)));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("Range au-delà de la fin : 416 avec « bytes */longueur »")
        void plageInsatisfiable() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenReturn(EnregistrementVocal.relu(contenu, FormatAudio.M4A, Duration.ofSeconds(4)));

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE).header(HttpHeaders.RANGE, "bytes=" + contenu.length + "-"))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes */" + contenu.length));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("message d'autrui ou inexistant : 403 « Message inaccessible »")
        void refuse() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenThrow(new AccesMessageRefuseException());

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Message inaccessible"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("message texte de sa conversation : 404")
        void pasUnMessageVocal() throws Exception {
            when(ecouterMessageVocal.execute(any())).thenThrow(new MessageVocalIntrouvableException());

            mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ce message n'est pas un message vocal"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("identifiant qui n'est pas un UUID : 400, jamais d'appel au use case")
        void identifiantInvalide() throws Exception {
            mvc.perform(get("/api/v1/messages/audio/{id}", "../../etc/passwd"))
                .andExpect(status().is4xxClientError());
            mvc.perform(get("/api/v1/messages/audio/{id}", "pas-un-uuid"))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(ecouterMessageVocal);
        }
    }

    @Test
    @DisplayName("sans authentification : refusé partout, aucun use case appelé, rien diffusé")
    void nonAuthentifie() throws Exception {
        mvc.perform(multipart("/api/v1/messages/audio").file(fichier("audio", "voix.ogg", "audio/ogg", new byte[]{1}))
                .param("conversationId", CONVERSATION.toString()))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/messages/audio/{id}", MESSAGE)).andExpect(status().isForbidden());

        verifyNoInteractions(envoyerMessageVocal, ecouterMessageVocal, messagingTemplate);
    }

    private static MockMultipartFile fichier(String partie, String nom, String type, byte[] contenu) {
        return new MockMultipartFile(partie, nom, type, contenu);
    }

    private static Message vocal() {
        return Message.builder().id(MESSAGE).conversationId(CONVERSATION).auteurId(LECTEUR).auteurNom("Awa")
            .audio(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofMillis(12_340)))
            .createdAt(LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000))
            .build();
    }
}

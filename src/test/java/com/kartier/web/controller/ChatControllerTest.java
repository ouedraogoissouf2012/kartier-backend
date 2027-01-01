package com.kartier.web.controller;

import com.kartier.application.port.in.GetConversationsUseCase;
import com.kartier.application.port.in.GetMessagesUseCase;
import com.kartier.application.port.in.GetOrCreateConversationUseCase;
import com.kartier.application.port.in.SendMessageUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du chat (#22), avec la vraie configuration de sécurité. Depuis #12, l'historique et le dernier message
 * d'une conversation mêlent textes et messages vocaux : un texte garde exactement sa forme, un message vocal porte
 * un texte de repli dans {@code contenu} pour les clients qui ne connaissent pas encore les messages vocaux.
 */
@WebMvcTest(controllers = ChatController.class)
@Import(SecurityConfig.class)
class ChatControllerTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime DATE = LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetOrCreateConversationUseCase getOrCreateConversation;

    @MockBean
    private SendMessageUseCase sendMessage;

    @MockBean
    private GetMessagesUseCase getMessages;

    @MockBean
    private GetConversationsUseCase getConversations;

    @MockBean
    private SimpMessagingTemplate messagingTemplate;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("historique : le lecteur transmis au use case est l'utilisateur du jeton")
    void historiqueAvecLecteurDuJeton() throws Exception {
        when(getMessages.execute(any())).thenReturn(Tranche.derniere(List.of()));

        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("taille", "20"))
            .andExpect(status().isOk());

        verify(getMessages).execute(new GetMessagesUseCase.Query(CONVERSATION, UUID.fromString(UTILISATEUR),
            new Pagination(20, null)));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("historique, anciens paramètres du mobile (page=0&size=50) : acceptés, la première page de 50 (#32)")
    void historiqueAnciensParametres() throws Exception {
        when(getMessages.execute(any())).thenReturn(Tranche.derniere(List.of()));

        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("page", "0").param("size", "50"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("size", "20"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("size", "20").param("taille", "20"))
            .andExpect(status().isOk());

        verify(getMessages).execute(new GetMessagesUseCase.Query(CONVERSATION, UUID.fromString(UTILISATEUR), Pagination.premiere()));
        verify(getMessages, times(2)).execute(new GetMessagesUseCase.Query(CONVERSATION, UUID.fromString(UTILISATEUR),
            new Pagination(20, null)));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("historique, page au-delà de 0, négative, ou size contredisant taille : 400 PAGINATION_INVALIDE, sans lecture (#32)")
    void historiqueAnciensParametresRefuses() throws Exception {
        for (String[] parametres : new String[][] {{"page", "1"}, {"page", "-1"}, {"size", "500"}, {"size", "0"}}) {
            mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param(parametres[0], parametres[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAGINATION_INVALIDE"));
        }
        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("size", "20").param("taille", "30"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PAGINATION_INVALIDE"))
            .andExpect(jsonPath("$.message").value("« size » et « taille » donnent deux tailles différentes : n'utiliser que « taille »"));
        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION).param("page", "2"))
            .andExpect(jsonPath("$.message")
                .value("« page » n'est plus prise en charge au-delà de 0 : suivre le curseur rendu par la page précédente"));

        verifyNoInteractions(getMessages);
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("historique d'une conversation d'autrui : 403")
    void historiqueRefuse() throws Exception {
        when(getMessages.execute(any())).thenThrow(new AccesConversationRefuseException());

        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("envoi dans une conversation d'autrui : 403 et AUCUNE diffusion temps réel")
    void envoiRefuseSansDiffusion() throws Exception {
        when(sendMessage.execute(any())).thenThrow(new AccesConversationRefuseException());

        mvc.perform(post("/api/v1/chat/messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":\"" + CONVERSATION + "\",\"contenu\":\"Message injecté\"}"))
            .andExpect(status().isForbidden());

        verifyNoInteractions(messagingTemplate);
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("envoi autorisé : 201 et diffusion sur le topic de la conversation, auteur issu du jeton")
    void envoiAutoriseDiffuse() throws Exception {
        when(sendMessage.execute(any())).thenReturn(Message.builder().id(UUID.randomUUID())
            .conversationId(CONVERSATION).auteurId(UUID.fromString(UTILISATEUR)).contenu("Bonjour").build());

        mvc.perform(post("/api/v1/chat/messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":\"" + CONVERSATION + "\",\"contenu\":\"Bonjour\"}"))
            .andExpect(status().isCreated());

        verify(sendMessage).execute(new SendMessageUseCase.Command(CONVERSATION, UUID.fromString(UTILISATEUR), "Bonjour"));
        verify(messagingTemplate).convertAndSend(eq("/topic/conversation." + CONVERSATION), any(Object.class));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("historique mixte (#12) : le texte inchangé (type TEXT, audio null), le vocal en AUDIO avec repli et chemin d'écoute")
    void historiqueMixte() throws Exception {
        UUID texte = UUID.randomUUID();
        UUID vocal = UUID.randomUUID();
        when(getMessages.execute(any())).thenReturn(Tranche.derniere(List.of(
            Message.builder().id(texte).conversationId(CONVERSATION).auteurId(UUID.fromString(UTILISATEUR)).auteurNom("Awa")
                .contenu("Bonjour").createdAt(DATE).build(),
            Message.builder().id(vocal).conversationId(CONVERSATION).auteurId(UUID.fromString(UTILISATEUR)).auteurNom("Awa")
                .audio(new ReferenceAudio(CLE, FormatAudio.M4A, Duration.ofSeconds(60))).createdAt(DATE).build())));

        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", CONVERSATION))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(texte.toString()))
            .andExpect(jsonPath("$[0].contenu").value("Bonjour"))
            .andExpect(jsonPath("$[0].auteurNom").value("Awa"))
            .andExpect(jsonPath("$[0].createdAt").value("2026-12-25T10:15:30.123456"))
            .andExpect(jsonPath("$[0].type").value("TEXT"))
            .andExpect(jsonPath("$[0].audio").value(nullValue()))
            .andExpect(jsonPath("$[1].type").value("AUDIO"))
            .andExpect(jsonPath("$[1].contenu").value("Message vocal (1:00)"))
            .andExpect(jsonPath("$[1].audio.dureeMs").value(60_000))
            .andExpect(jsonPath("$[1].audio.format").value("M4A"))
            .andExpect(jsonPath("$[1].audio.typeMime").value("audio/mp4"))
            .andExpect(jsonPath("$[1].audio.url").value("/api/v1/messages/audio/" + vocal))
            .andExpect(content().string(not(containsString(CLE))));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("liste des conversations (#12) : un dernier message vocal est présenté comme dans l'historique")
    void dernierMessageVocal() throws Exception {
        UUID vocal = UUID.randomUUID();
        when(getConversations.execute(new GetConversationsUseCase.Query(UUID.fromString(UTILISATEUR), Pagination.premiere())))
            .thenReturn(Tranche.derniere(List.of(Conversation.builder()
            .id(CONVERSATION).clientId(UUID.fromString(UTILISATEUR)).prestataireId(UUID.randomUUID())
            .dernierMessage(Message.builder().id(vocal).conversationId(CONVERSATION).auteurId(UUID.fromString(UTILISATEUR))
                .audio(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofMillis(7_200))).createdAt(DATE).build())
            .createdAt(DATE).build())));

        mvc.perform(get("/api/v1/chat/conversations"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].dernierMessage.type").value("AUDIO"))
            .andExpect(jsonPath("$[0].dernierMessage.contenu").value("Message vocal (0:07)"))
            .andExpect(jsonPath("$[0].dernierMessage.audio.url").value("/api/v1/messages/audio/" + vocal))
            .andExpect(content().string(not(containsString(CLE))));
    }
}

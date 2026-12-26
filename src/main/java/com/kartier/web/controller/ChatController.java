package com.kartier.web.controller;

import com.kartier.application.port.in.*;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.request.SendMessageRequest;
import com.kartier.web.dto.response.ConversationResponse;
import com.kartier.web.dto.response.MessageResponse;
import com.kartier.web.pagination.PaginationHttp;
import com.kartier.web.websocket.DestinationsStomp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@Tag(name = "Chat", description = "Conversations et messages")
@SecurityRequirement(name = "bearerAuth")
public class ChatController {

    private final GetOrCreateConversationUseCase getOrCreateConversation;
    private final SendMessageUseCase sendMessage;
    private final GetMessagesUseCase getMessages;
    private final GetConversationsUseCase getConversations;
    private final SimpMessagingTemplate messagingTemplate;

    // ---- REST : historique & création ----

    @GetMapping("/conversations")
    @Operation(summary = "Lister mes conversations, la plus récente d'abord, par pages (#32)",
        description = "Sans paramètre : les 50 conversations les plus récentes. Page suivante : en-tête X-Curseur-Suivant.")
    public ResponseEntity<List<ConversationResponse>> getMyConversations(
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        UUID userId = UUID.fromString(auth.getName());
        return PaginationHttp.reponse(getConversations
            .execute(new GetConversationsUseCase.Query(userId, Pagination.de(taille, curseur)))
            .map(this::toConvResponse));
    }

    @PostMapping("/conversations")
    @Operation(summary = "Ouvrir ou récupérer une conversation")
    public ResponseEntity<ConversationResponse> openConversation(
        @RequestParam UUID prestataireId,
        @RequestParam(required = false) UUID demandeId,
        Authentication auth
    ) {
        UUID clientId = UUID.fromString(auth.getName());
        Conversation conv = getOrCreateConversation.execute(
            new GetOrCreateConversationUseCase.Command(clientId, prestataireId, demandeId)
        );
        return ResponseEntity.status(HttpStatus.OK).body(toConvResponse(conv));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    @Operation(summary = "Historique des messages, en remontant le temps par pages (#32)",
        description = """
            La première page contient les messages les plus récents ; chaque page est rendue dans l'ordre chronologique \
            (du plus ancien au plus récent) et l'en-tête X-Curseur-Suivant mène aux messages qui la précèdent. Avant #32, \
            la page 0 contenait les 50 messages les plus ANCIENS. Les anciens paramètres restent acceptés : size \
            (synonyme de taille) et page, à 0 seulement (400 PAGINATION_INVALIDE au-delà : suivre le curseur).""")
    public ResponseEntity<List<MessageResponse>> getHistory(
        @PathVariable UUID conversationId,
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        @Parameter(description = "Obsolète (#32) : seule la valeur 0 est acceptée ; suivre le curseur.", deprecated = true)
        @RequestParam(name = "page", required = false) Integer page,
        @Parameter(description = "Obsolète (#32) : synonyme de taille.", deprecated = true)
        @RequestParam(name = "size", required = false) Integer size,
        Authentication auth
    ) {
        UUID lecteurId = UUID.fromString(auth.getName());
        Pagination pagination = PaginationHttp.historique(taille, curseur, page, size);
        return PaginationHttp.reponse(getMessages
            .execute(new GetMessagesUseCase.Query(conversationId, lecteurId, pagination))
            .map(MessageResponse::from));
    }

    // ---- REST : envoi de message (+ push WebSocket) ----

    @PostMapping("/messages")
    @Operation(summary = "Envoyer un message")
    public ResponseEntity<MessageResponse> send(
        @Valid @RequestBody SendMessageRequest request,
        Authentication auth
    ) {
        UUID auteurId = UUID.fromString(auth.getName());
        Message saved = sendMessage.execute(
            new SendMessageUseCase.Command(request.conversationId(), auteurId, request.contenu())
        );

        MessageResponse response = MessageResponse.from(saved);

        // Push temps réel via STOMP vers les abonnés de la conversation
        messagingTemplate.convertAndSend(DestinationsStomp.conversation(request.conversationId()), response);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ---- Mappers ----

    /** Le dernier message, texte ou vocal, est présenté comme dans l'historique ({@link MessageResponse#from}, #12). */
    private ConversationResponse toConvResponse(Conversation c) {
        return new ConversationResponse(
            c.getId(), c.getClientId(), c.getClientNom(),
            c.getPrestataireId(), c.getPrestataireNom(),
            c.getDemandeId(),
            c.getDernierMessage() != null ? MessageResponse.from(c.getDernierMessage()) : null,
            c.getCreatedAt()
        );
    }
}

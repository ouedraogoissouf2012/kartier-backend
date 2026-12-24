package com.kartier.web.controller;

import com.kartier.application.port.in.*;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.web.dto.request.SendMessageRequest;
import com.kartier.web.dto.response.ConversationResponse;
import com.kartier.web.dto.response.MessageResponse;
import io.swagger.v3.oas.annotations.Operation;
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
    @Operation(summary = "Lister mes conversations")
    public ResponseEntity<List<ConversationResponse>> getMyConversations(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(
            getConversations.execute(userId).stream().map(this::toConvResponse).toList()
        );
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
    @Operation(summary = "Historique des messages")
    public ResponseEntity<List<MessageResponse>> getHistory(
        @PathVariable UUID conversationId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size,
        Authentication auth
    ) {
        UUID lecteurId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(
            getMessages.execute(new GetMessagesUseCase.Query(conversationId, lecteurId, page, size))
                .stream().map(this::toMsgResponse).toList()
        );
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

        MessageResponse response = toMsgResponse(saved);

        // Push temps réel via STOMP vers les abonnés de la conversation
        messagingTemplate.convertAndSend(
            "/topic/conversation." + request.conversationId(),
            response
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ---- Mappers ----

    private MessageResponse toMsgResponse(Message m) {
        return new MessageResponse(
            m.getId(), m.getConversationId(), m.getAuteurId(),
            m.getAuteurNom(), m.getContenu(), m.isLu(), m.getCreatedAt()
        );
    }

    private ConversationResponse toConvResponse(Conversation c) {
        return new ConversationResponse(
            c.getId(), c.getClientId(), c.getClientNom(),
            c.getPrestataireId(), c.getPrestataireNom(),
            c.getDemandeId(),
            c.getDernierMessage() != null ? toMsgResponse(c.getDernierMessage()) : null,
            c.getCreatedAt()
        );
    }
}

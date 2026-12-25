package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.LoadMessagePort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.infrastructure.persistence.entity.ConversationEntity;
import com.kartier.infrastructure.persistence.entity.MessageEntity;
import com.kartier.infrastructure.persistence.repository.ConversationJpaRepository;
import com.kartier.infrastructure.persistence.repository.MessageJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ConversationPersistenceAdapter implements ConversationPort, LoadMessagePort {

    private final ConversationJpaRepository convRepo;
    private final MessageJpaRepository msgRepo;
    private final UserJpaRepository userRepo;

    @Override
    public Conversation save(Conversation conv) {
        ConversationEntity entity = ConversationEntity.builder()
            .clientId(conv.getClientId())
            .prestataireId(conv.getPrestataireId())
            .demandeId(conv.getDemandeId())
            .build();
        ConversationEntity saved = convRepo.save(entity);
        return toDomain(saved, conv.getClientNom(), conv.getPrestataireNom());
    }

    @Override
    public Optional<Conversation> findByClientAndPrestataire(UUID clientId, UUID prestataireId, UUID demandeId) {
        return convRepo.findExisting(clientId, prestataireId, demandeId)
            .map(e -> toDomainWithNames(e));
    }

    @Override
    public List<Conversation> findByUserId(UUID userId) {
        return convRepo.findByUserId(userId).stream()
            .map(this::toDomainWithNames)
            .toList();
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return convRepo.findById(id).map(this::toDomainWithNames);
    }

    /** Texte ou message vocal (#12), avec la date fixée par le domaine. */
    @Override
    public Message saveMessage(Message message) {
        ReferenceAudio audio = message.getAudio();
        MessageEntity entity = MessageEntity.builder()
            .conversationId(message.getConversationId())
            .auteurId(message.getAuteurId())
            .type(message.getType())
            .contenu(message.getContenu())
            .cleAudio(audio == null ? null : audio.cle())
            .formatAudio(audio == null ? null : audio.format())
            .dureeAudioMs(audio == null ? null : Math.toIntExact(audio.duree().toMillis()))
            .lu(false)
            .createdAt(message.getCreatedAt())
            .build();
        MessageEntity saved = msgRepo.save(entity);
        return toMessageDomain(saved, message.getAuteurNom());
    }

    @Override
    public Optional<Message> findMessageById(UUID messageId) {
        return msgRepo.findById(messageId).map(e -> toMessageDomain(e, findAuteurNom(e.getAuteurId())));
    }

    @Override
    public List<Message> findMessages(UUID conversationId, int page, int size) {
        return msgRepo.findByConversationId(conversationId, PageRequest.of(page, size))
            .stream()
            .map(e -> toMessageDomain(e, findAuteurNom(e.getAuteurId())))
            .toList();
    }

    @Override
    public String findAuteurNom(UUID auteurId) {
        return userRepo.findById(auteurId)
            .map(u -> u.getNom())
            .orElse("Inconnu");
    }

    private Conversation toDomain(ConversationEntity e, String clientNom, String prestaNom) {
        return Conversation.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .clientId(e.getClientId())
            .clientNom(clientNom)
            .prestataireId(e.getPrestataireId())
            .prestataireNom(prestaNom)
            .createdAt(e.getCreatedAt())
            .build();
    }

    private Conversation toDomainWithNames(ConversationEntity e) {
        String clientNom = findAuteurNom(e.getClientId());
        String prestaNom = findAuteurNom(e.getPrestataireId());
        return toDomain(e, clientNom, prestaNom);
    }

    private Message toMessageDomain(MessageEntity e, String auteurNom) {
        return Message.builder()
            .id(e.getId())
            .conversationId(e.getConversationId())
            .auteurId(e.getAuteurId())
            .auteurNom(auteurNom)
            .contenu(e.getContenu())
            .audio(e.getType() == TypeMessage.AUDIO
                ? new ReferenceAudio(e.getCleAudio(), e.getFormatAudio(), Duration.ofMillis(e.getDureeAudioMs()))
                : null)
            .lu(e.isLu())
            .createdAt(e.getCreatedAt())
            .build();
    }
}

package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.LoadMessagePort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.ConversationEntity;
import com.kartier.infrastructure.persistence.entity.MessageEntity;
import com.kartier.infrastructure.persistence.repository.ConversationAvecNoms;
import com.kartier.infrastructure.persistence.repository.ConversationJpaRepository;
import com.kartier.infrastructure.persistence.repository.MessageAvecAuteur;
import com.kartier.infrastructure.persistence.repository.MessageJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistance des conversations et des messages. Chaque lecture rend les noms des participants, ou de l'auteur, dans la
 * même instruction SQL ({@link ConversationJpaRepository#AVEC_NOMS}, {@link MessageJpaRepository#AVEC_AUTEUR}, #31).
 */
@Component
@RequiredArgsConstructor
public class ConversationPersistenceAdapter implements ConversationPort, LoadMessagePort {

    /** Nom affiché d'un compte introuvable. */
    static final String NOM_INCONNU = "Inconnu";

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
        return convRepo.findExistingAvecNoms(clientId, prestataireId, demandeId)
            .map(ConversationPersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<Conversation> findByUserId(UUID userId, Pagination pagination) {
        List<ConversationAvecNoms> lues = pagination.curseur()
            .map(apres -> convRepo.findAvecNomsByUserIdApres(userId, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> convRepo.findAvecNomsByUserId(userId, Tranches.limite(pagination)));
        return Tranches.de(lues, pagination,
            lue -> new Curseur(lue.conversation().getCreatedAt(), lue.conversation().getId()),
            ConversationPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return convRepo.findAvecNomsById(id).map(ConversationPersistenceAdapter::toDomain);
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
        return msgRepo.findAvecAuteurById(messageId).map(ConversationPersistenceAdapter::toMessageDomain);
    }

    @Override
    public Tranche<Message> findMessages(UUID conversationId, Pagination pagination) {
        List<MessageAvecAuteur> lus = pagination.curseur()
            .map(apres -> msgRepo.findAvecAuteurByConversationIdApres(conversationId, apres.date(), apres.id(),
                Tranches.limite(pagination)))
            .orElseGet(() -> msgRepo.findAvecAuteurByConversationId(conversationId, Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.message().getCreatedAt(), lu.message().getId()),
            ConversationPersistenceAdapter::toMessageDomain);
    }

    @Override
    public String findAuteurNom(UUID auteurId) {
        return userRepo.findById(auteurId)
            .map(u -> u.getNom())
            .orElse(NOM_INCONNU);
    }

    private static Conversation toDomain(ConversationAvecNoms lue) {
        return toDomain(lue.conversation(), nomAffiche(lue.clientNom()), nomAffiche(lue.prestataireNom()));
    }

    private static Conversation toDomain(ConversationEntity e, String clientNom, String prestaNom) {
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

    private static Message toMessageDomain(MessageAvecAuteur lu) {
        return toMessageDomain(lu.message(), nomAffiche(lu.auteurNom()));
    }

    private static Message toMessageDomain(MessageEntity e, String auteurNom) {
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

    /** Le nom lu, ou {@value #NOM_INCONNU} pour un compte introuvable, comme {@link #findAuteurNom}. */
    private static String nomAffiche(String nom) {
        return nom != null ? nom : NOM_INCONNU;
    }
}

package com.kartier.application.service;

import com.kartier.application.port.in.EnvoyerMessageVocalUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.StockageMessageVocalPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.domain.model.audio.ReferenceAudio;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Envoi d'un message vocal (#12). Tout est contrôlé avant la première écriture : la participation d'abord (un tiers
 * n'apprend rien de la validité de son fichier), puis le fichier (taille, format réel, structure, durée mesurée).
 * Ensuite seulement, le fichier est stocké et le message enregistré.
 *
 * <p>Atomicité : le stockage suit la transaction de ce use case. Si l'enregistrement du message échoue, la transaction
 * est annulée et le fichier, déjà écrit, est effacé : aucun fichier sans message.
 */
@Service
@Transactional
public class EnvoyerMessageVocalService implements EnvoyerMessageVocalUseCase {

    private final ConversationPort conversationPort;
    private final StockageMessageVocalPort stockage;
    private final Clock horloge;

    public EnvoyerMessageVocalService(ConversationPort conversationPort, StockageMessageVocalPort stockage, Clock horloge) {
        this.conversationPort = conversationPort;
        this.stockage = stockage;
        this.horloge = horloge;
    }

    @Override
    public Message execute(Command command) {
        // Seul un participant envoie ; conversation inexistante et conversation d'autrui sont indiscernables (#22).
        conversationPort.findById(command.conversationId())
            .filter(conversation -> conversation.participe(command.auteurId()))
            .orElseThrow(AccesConversationRefuseException::new);
        EnregistrementVocal enregistrement = EnregistrementVocal.depuis(command.contenu());

        String cle = stockage.enregistrer(enregistrement.contenu());
        Message message = Message.vocal(command.conversationId(), command.auteurId(),
            conversationPort.findAuteurNom(command.auteurId()),
            new ReferenceAudio(cle, enregistrement.format(), enregistrement.duree()),
            LocalDateTime.now(horloge));
        return conversationPort.saveMessage(message);
    }
}

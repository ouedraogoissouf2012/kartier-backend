package com.kartier.application.service;

import com.kartier.application.port.in.EcouterMessageVocalUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.LoadMessagePort;
import com.kartier.application.port.out.StockageMessageVocalPort;
import com.kartier.domain.exception.AccesMessageRefuseException;
import com.kartier.domain.exception.MessageVocalIntrouvableException;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.domain.model.audio.ReferenceAudio;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Écoute d'un message vocal (#12) par un participant de sa conversation. Contrôles dans cet ordre :
 * <ol>
 *   <li>le message existe et sa conversation compte le lecteur parmi ses participants ; sinon, même refus pour un
 *       message inexistant que pour celui d'autrui, quel que soit son type ;</li>
 *   <li>le message est un message vocal ; sinon 404 (seul un participant peut l'apprendre).</li>
 * </ol>
 * Le fichier n'est lu qu'après ces contrôles.
 */
@Service
@Transactional(readOnly = true)
public class EcouterMessageVocalService implements EcouterMessageVocalUseCase {

    private final LoadMessagePort loadMessagePort;
    private final ConversationPort conversationPort;
    private final StockageMessageVocalPort stockage;

    public EcouterMessageVocalService(LoadMessagePort loadMessagePort, ConversationPort conversationPort,
                                      StockageMessageVocalPort stockage) {
        this.loadMessagePort = loadMessagePort;
        this.conversationPort = conversationPort;
        this.stockage = stockage;
    }

    @Override
    public EnregistrementVocal execute(Query query) {
        Message message = loadMessagePort.findMessageById(query.messageId())
            .filter(trouve -> conversationPort.findById(trouve.getConversationId())
                .filter(conversation -> conversation.participe(query.lecteurId()))
                .isPresent())
            .orElseThrow(AccesMessageRefuseException::new);
        if (!message.estVocal()) {
            throw new MessageVocalIntrouvableException();
        }
        ReferenceAudio audio = message.getAudio();
        return EnregistrementVocal.relu(stockage.lire(audio.cle()), audio.format(), audio.duree());
    }
}

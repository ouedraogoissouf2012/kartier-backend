package com.kartier.application.service;

import com.kartier.application.port.in.RepondreSessionVideoUseCase;
import com.kartier.application.port.out.DiffusionVideoPort;
import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.application.port.out.SaveSessionVideoPort;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Réponse du destinataire à une proposition de consultation vidéo (#40) : rejoindre ou décliner. La règle est
 * {@link SessionVideo#repondre} ; ici : charger, appliquer, enregistrer sous condition d'état, annoncer.
 *
 * <p>Aucune notification in-app : l'initiateur attend devant son écran, la diffusion STOMP le renseigne. Une
 * notification de plus ne ferait qu'encombrer sa boîte (ADR 0019).
 */
@Service
@Transactional
public class RepondreSessionVideoService implements RepondreSessionVideoUseCase {

    private final LoadSessionVideoPort loadSessionVideoPort;
    private final SaveSessionVideoPort saveSessionVideoPort;
    private final DiffusionVideoPort diffusionVideoPort;
    private final Clock horloge;

    public RepondreSessionVideoService(LoadSessionVideoPort loadSessionVideoPort,
                                       SaveSessionVideoPort saveSessionVideoPort,
                                       DiffusionVideoPort diffusionVideoPort, Clock horloge) {
        this.loadSessionVideoPort = loadSessionVideoPort;
        this.saveSessionVideoPort = saveSessionVideoPort;
        this.diffusionVideoPort = diffusionVideoPort;
        this.horloge = horloge;
    }

    @Override
    public SessionVideo execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        SessionVideo session = loadSessionVideoPort.findById(command.sessionId())
            .orElseThrow(AccesSessionVideoRefuseException::sessionInaccessible);
        StatutSessionVideo statutAvant = session.getStatut();

        SessionVideo repondue = session.repondre(command.userId(), command.cible(), maintenant);
        SessionVideo enregistree = saveSessionVideoPort.enregistrerTransition(statutAvant, repondue);

        diffusionVideoPort.diffuserEtat(enregistree);
        return enregistree;
    }
}

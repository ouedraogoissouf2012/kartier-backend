package com.kartier.application.service;

import com.kartier.application.port.in.CheckSessionVideoAccessUseCase;
import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.video.SessionVideo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Autorise l'abonnement STOMP à une session de consultation vidéo (#40) : ses deux participants, et personne d'autre.
 * La règle est {@link SessionVideo#participe}.
 *
 * <p>L'état n'est pas examiné : un participant s'abonne <b>avant</b> de répondre, et reste abonné après la fin pour
 * recevoir l'annonce de clôture. C'est la circulation des signaux, contrôlée à chaque relais par
 * {@code TransmettreSignalVideoService}, qui dépend de l'état — pas l'écoute.
 */
@Service
@Transactional(readOnly = true)
public class CheckSessionVideoAccessService implements CheckSessionVideoAccessUseCase {

    private final LoadSessionVideoPort loadSessionVideoPort;

    public CheckSessionVideoAccessService(LoadSessionVideoPort loadSessionVideoPort) {
        this.loadSessionVideoPort = loadSessionVideoPort;
    }

    @Override
    public void execute(Query query) {
        SessionVideo session = loadSessionVideoPort.findById(query.sessionId())
            .orElseThrow(AccesSessionVideoRefuseException::sessionInaccessible);
        if (!session.participe(query.userId())) {
            throw AccesSessionVideoRefuseException.sessionInaccessible();
        }
    }
}

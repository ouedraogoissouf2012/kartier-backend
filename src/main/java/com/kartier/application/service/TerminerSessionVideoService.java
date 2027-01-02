package com.kartier.application.service;

import com.kartier.application.port.in.TerminerSessionVideoUseCase;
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
 * Fin d'une consultation vidéo (#40) : raccrocher, ou retirer une proposition restée sans réponse. La règle est
 * {@link SessionVideo#terminer} ; ici : charger, appliquer, enregistrer sous condition d'état, annoncer à l'autre.
 *
 * <p>C'est cette transition qui ferme la ligne du journal : sans elle, une session resterait « en cours » sans durée.
 */
@Service
@Transactional
public class TerminerSessionVideoService implements TerminerSessionVideoUseCase {

    private final LoadSessionVideoPort loadSessionVideoPort;
    private final SaveSessionVideoPort saveSessionVideoPort;
    private final DiffusionVideoPort diffusionVideoPort;
    private final Clock horloge;

    public TerminerSessionVideoService(LoadSessionVideoPort loadSessionVideoPort,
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

        SessionVideo terminee = session.terminer(command.userId(), maintenant);
        SessionVideo enregistree = saveSessionVideoPort.enregistrerTransition(statutAvant, terminee);

        diffusionVideoPort.diffuserEtat(enregistree);
        return enregistree;
    }
}

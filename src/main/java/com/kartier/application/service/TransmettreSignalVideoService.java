package com.kartier.application.service;

import com.kartier.application.port.in.TransmettreSignalVideoUseCase;
import com.kartier.application.port.out.DiffusionVideoPort;
import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.video.SessionVideo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Relais d'un signal de négociation WebRTC (#40). La règle est {@link SessionVideo#destinataireDuSignal} : l'émetteur
 * participe, la session est ouverte, la proposition n'a pas expiré. Ici : charger, contrôler, diffuser.
 *
 * <p>Rien n'est écrit. La transaction reste nécessaire : la diffusion n'a lieu qu'après sa validation
 * ({@link DiffusionVideoPort}), et le contrôle lit la session. En lecture seule, donc : un relais ne modifie rien.
 *
 * <p>Le contenu du signal n'est ni enregistré ni journalisé — SDP et candidats ICE portent les adresses IP des deux
 * appareils (ADR 0019).
 */
@Service
@Transactional(readOnly = true)
public class TransmettreSignalVideoService implements TransmettreSignalVideoUseCase {

    private final LoadSessionVideoPort loadSessionVideoPort;
    private final DiffusionVideoPort diffusionVideoPort;
    private final Clock horloge;

    public TransmettreSignalVideoService(LoadSessionVideoPort loadSessionVideoPort,
                                         DiffusionVideoPort diffusionVideoPort, Clock horloge) {
        this.loadSessionVideoPort = loadSessionVideoPort;
        this.diffusionVideoPort = diffusionVideoPort;
        this.horloge = horloge;
    }

    @Override
    public void execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        SessionVideo session = loadSessionVideoPort.findById(command.sessionId())
            .orElseThrow(AccesSessionVideoRefuseException::sessionInaccessible);

        // Lève si l'émetteur ne participe pas, si la session est close ou si la proposition a expiré.
        session.destinataireDuSignal(command.emetteurId(), maintenant);

        diffusionVideoPort.diffuserSignal(session, command.emetteurId(), command.signal());
    }
}

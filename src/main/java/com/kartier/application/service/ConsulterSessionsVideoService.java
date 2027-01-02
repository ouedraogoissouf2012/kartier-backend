package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterSessionsVideoUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.video.SessionVideo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Journal des consultations vidéo d'une demande (#40), troisième critère de l'issue. Lisible par les deux
 * participants de la demande, et par personne d'autre : le refus est le même pour un tiers que pour une demande
 * inexistante (anti-énumération, ADR 0007).
 *
 * <p>Le journal est celui des <em>sessions</em> : qui a proposé, qui a répondu, quand, et combien de temps. Aucun
 * contenu de signal n'y figure.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterSessionsVideoService implements ConsulterSessionsVideoUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadSessionVideoPort loadSessionVideoPort;

    public ConsulterSessionsVideoService(LoadDemandePort loadDemandePort, LoadSessionVideoPort loadSessionVideoPort) {
        this.loadDemandePort = loadDemandePort;
        this.loadSessionVideoPort = loadSessionVideoPort;
    }

    @Override
    public List<SessionVideo> execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(AccesSessionVideoRefuseException::reserveeAuxParticipantsDeLaDemande);
        demande.participant(query.userId())
            .orElseThrow(AccesSessionVideoRefuseException::reserveeAuxParticipantsDeLaDemande);

        return loadSessionVideoPort.findByDemandeId(demande.getId());
    }
}

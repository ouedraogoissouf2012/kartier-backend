package com.kartier.application.service;

import com.kartier.application.port.in.LibererSequestreUseCase;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.sequestre.AvisSequestre;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.Sequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Le client confirme la prestation terminée et libère les fonds au prestataire (#5). Les règles appartiennent au
 * domaine : {@link Sequestre#libererSurConfirmation}. Ici, le contrat de l'ADR 0002 : verrouiller la demande (l'ouverture
 * d'un litige prend le même verrou, aucun litige ne peut s'ouvrir entre la lecture et l'enregistrement), lire le
 * séquestre et les litiges sous ce verrou, appliquer, enregistrer sous condition, prévenir le prestataire.
 */
@Service
@Transactional
public class LibererSequestreService implements LibererSequestreUseCase {

    private final LockDemandePort lockDemandePort;
    private final LoadSequestrePort loadSequestrePort;
    private final SaveSequestrePort saveSequestrePort;
    private final LoadLitigePort loadLitigePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public LibererSequestreService(LockDemandePort lockDemandePort, LoadSequestrePort loadSequestrePort,
                                   SaveSequestrePort saveSequestrePort, LoadLitigePort loadLitigePort,
                                   NotificationPort notificationPort, Clock horloge) {
        this.lockDemandePort = lockDemandePort;
        this.loadSequestrePort = loadSequestrePort;
        this.saveSequestrePort = saveSequestrePort;
        this.loadLitigePort = loadLitigePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public EtatSequestre execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Demande demande = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(AccesSequestreRefuseException::demandeInaccessible);
        Sequestre.exigerParticipant(demande, command.userId());
        Sequestre avant = loadSequestrePort.findByDemandeId(demande.getId()).orElseThrow(SequestreIntrouvableException::new);
        SituationLitigieuse situation = SituationLitigieuse.de(demande, loadLitigePort.findByDemandeId(demande.getId()));

        Sequestre libere = saveSequestrePort.enregistrer(avant,
            avant.libererSurConfirmation(demande, command.userId(), situation, maintenant));

        AvisSequestre.apresCloture(libere, demande).forEach(notificationPort::send);
        return EtatSequestre.de(libere, demande, situation);
    }
}

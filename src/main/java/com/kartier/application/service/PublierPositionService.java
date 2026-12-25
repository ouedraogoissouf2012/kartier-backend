package com.kartier.application.service;

import com.kartier.application.port.in.PublierPositionUseCase;
import com.kartier.application.port.out.DiffuserPositionPort;
import com.kartier.application.port.out.LoadPositionSuiviPort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.SavePositionSuiviPort;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.PositionSuivi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Publication de la position du prestataire (#11). Les règles (qui publie, quand, quelles coordonnées, à quelle
 * fréquence) appartiennent au domaine : {@link PositionSuivi}. Ici : verrouiller la demande, tout contrôler avant la
 * première écriture, enregistrer, puis demander la diffusion (effective après validation de la transaction).
 *
 * <p>Le verrou de la demande sérialise la publication avec sa clôture ({@code UpdateDemandeStatutService}, qui efface
 * la position) et avec les autres publications de la même demande (intervalle minimal) : aucune position ne survit à
 * la clôture, même envoyée au même instant.
 */
@Service
@Transactional
public class PublierPositionService implements PublierPositionUseCase {

    private final LockDemandePort lockDemandePort;
    private final LoadPositionSuiviPort loadPositionSuiviPort;
    private final SavePositionSuiviPort savePositionSuiviPort;
    private final DiffuserPositionPort diffuserPositionPort;
    private final Clock horloge;

    public PublierPositionService(LockDemandePort lockDemandePort, LoadPositionSuiviPort loadPositionSuiviPort,
                                  SavePositionSuiviPort savePositionSuiviPort, DiffuserPositionPort diffuserPositionPort,
                                  Clock horloge) {
        this.lockDemandePort = lockDemandePort;
        this.loadPositionSuiviPort = loadPositionSuiviPort;
        this.savePositionSuiviPort = savePositionSuiviPort;
        this.diffuserPositionPort = diffuserPositionPort;
        this.horloge = horloge;
    }

    @Override
    public PositionSuivi execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Demande demande = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(AccesSuiviRefuseException::demandeInaccessible);

        PositionSuivi position = PositionSuivi.publier(demande, command.userId(), command.latitude(), command.longitude(), maintenant);
        loadPositionSuiviPort.findByDemandeId(demande.getId())
            .ifPresent(precedente -> precedente.exigerIntervalleRespectePar(position));

        savePositionSuiviPort.enregistrer(position);
        diffuserPositionPort.diffuser(position);
        return position;
    }
}

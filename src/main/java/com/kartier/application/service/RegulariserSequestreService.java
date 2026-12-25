package com.kartier.application.service;

import com.kartier.application.port.in.RegulariserSequestreUseCase;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.sequestre.AvisSequestre;
import com.kartier.domain.model.sequestre.Sequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Régularisation d'un séquestre par la tâche planifiée (#5) : libération automatique, remboursement, décision d'un
 * litige, annulation. Les règles appartiennent au domaine : {@link Sequestre#regulariser}. Ici, le contrat de l'ADR 0002 :
 * <ol>
 *   <li>verrouiller la demande ; l'ouverture d'un litige, la libération par le client, l'encaissement et une autre
 *       instance de cette tâche prennent le même verrou et s'exécutent l'une après l'autre ;</li>
 *   <li>lire le séquestre et les litiges <b>sous ce verrou</b> : une seconde instance voit le séquestre déjà réglé par
 *       la première, et ne fait rien ;</li>
 *   <li>enregistrer sous condition (statut et règlement lus) : dernier rempart si un chemin d'écriture oubliait le
 *       verrou, le second écrit 0 ligne et échoue au lieu de régler deux fois.</li>
 * </ol>
 */
@Service
@Transactional
public class RegulariserSequestreService implements RegulariserSequestreUseCase {

    private final LoadSequestrePort loadSequestrePort;
    private final SaveSequestrePort saveSequestrePort;
    private final LockDemandePort lockDemandePort;
    private final LoadLitigePort loadLitigePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public RegulariserSequestreService(LoadSequestrePort loadSequestrePort, SaveSequestrePort saveSequestrePort,
                                       LockDemandePort lockDemandePort, LoadLitigePort loadLitigePort,
                                       NotificationPort notificationPort, Clock horloge) {
        this.loadSequestrePort = loadSequestrePort;
        this.saveSequestrePort = saveSequestrePort;
        this.lockDemandePort = lockDemandePort;
        this.loadLitigePort = loadLitigePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Optional<Sequestre> execute(UUID sequestreId) {
        UUID demandeId = loadSequestrePort.findDemandeIdDe(sequestreId).orElseThrow(SequestreIntrouvableException::new);
        Demande demande = lockDemandePort.chargerEtVerrouiller(demandeId)
            .orElseThrow(() -> new IllegalStateException("Séquestre " + sequestreId + " sans demande : " + demandeId));
        // Après le verrou : l'heure de la décision est postérieure à toute opération qui l'a précédé.
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Sequestre avant = loadSequestrePort.findById(sequestreId).orElseThrow(SequestreIntrouvableException::new);
        SituationLitigieuse situation = SituationLitigieuse.de(demande, loadLitigePort.findByDemandeId(demandeId));

        Optional<Sequestre> apres = avant.regulariser(demande, situation, maintenant);
        if (apres.isEmpty()) {
            return Optional.empty();
        }
        Sequestre enregistre = saveSequestrePort.enregistrer(avant, apres.get());
        AvisSequestre.apresCloture(enregistre, demande).forEach(notificationPort::send);
        return Optional.of(enregistre);
    }
}

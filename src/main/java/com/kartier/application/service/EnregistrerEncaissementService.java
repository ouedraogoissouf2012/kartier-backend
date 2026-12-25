package com.kartier.application.service;

import com.kartier.application.port.in.EnregistrerEncaissementUseCase;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.sequestre.AvisSequestre;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Encaissement d'un séquestre confirmé par le prestataire de paiement (#5, appelé par #4). Les règles (montant exact,
 * confirmation rejouée, second paiement, paiement après annulation) appartiennent au domaine :
 * {@link Sequestre#encaisser}. Ici : verrouiller la demande, relire le séquestre sous ce verrou, appliquer, enregistrer
 * sous condition, prévenir les parties.
 *
 * <p>Comme toute écriture d'un séquestre, celle-ci verrouille d'abord la demande : elle s'exécute l'une après l'autre
 * avec la tâche planifiée (annulation d'un séquestre dont la demande vient d'être annulée) et avec l'ouverture d'un
 * litige. Le séquestre n'est chargé qu'après le verrou ({@link LoadSequestrePort#findDemandeIdDe}) : il est lu tel que
 * l'a laissé la dernière opération validée.
 */
@Service
@Transactional
public class EnregistrerEncaissementService implements EnregistrerEncaissementUseCase {

    private final LoadSequestrePort loadSequestrePort;
    private final SaveSequestrePort saveSequestrePort;
    private final LockDemandePort lockDemandePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public EnregistrerEncaissementService(LoadSequestrePort loadSequestrePort, SaveSequestrePort saveSequestrePort,
                                          LockDemandePort lockDemandePort, NotificationPort notificationPort, Clock horloge) {
        this.loadSequestrePort = loadSequestrePort;
        this.saveSequestrePort = saveSequestrePort;
        this.lockDemandePort = lockDemandePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Sequestre execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        UUID demandeId = loadSequestrePort.findDemandeIdDe(command.sequestreId())
            .orElseThrow(SequestreIntrouvableException::new);
        Demande demande = lockDemandePort.chargerEtVerrouiller(demandeId)
            .orElseThrow(() -> new IllegalStateException("Séquestre " + command.sequestreId() + " sans demande : " + demandeId));
        Sequestre avant = loadSequestrePort.findById(command.sequestreId()).orElseThrow(SequestreIntrouvableException::new);

        Optional<Sequestre> apres = avant.encaisser(command.referenceEncaissement(), command.montantRecuXof(), maintenant);
        if (apres.isEmpty()) {
            return avant;
        }
        Sequestre enregistre = saveSequestrePort.enregistrer(avant, apres.get());

        List<Notification> avis = enregistre.getStatut() == StatutSequestre.HELD
            ? AvisSequestre.apresEncaissement(enregistre, demande)
            : AvisSequestre.apresCloture(enregistre, demande);
        avis.forEach(notificationPort::send);
        return enregistre;
    }
}

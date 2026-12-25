package com.kartier.application.service;

import com.kartier.application.port.in.TransmettreReglementUseCase;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.application.port.out.ReglementSequestrePort.Indisponible;
import com.kartier.application.port.out.ReglementSequestrePort.Transmis;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.sequestre.Sequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Transmission de l'ordre de règlement d'un séquestre réglé au prestataire de paiement (#5, port implémenté par #4).
 * Le statut du séquestre est définitif : seul le règlement change, enregistré sous condition (encore à transmettre).
 *
 * <p>Pas de verrou sur la demande : aucune règle métier ne dépend plus de ses litiges. Deux instances peuvent transmettre
 * le même ordre : le prestataire de paiement l'exécute une seule fois (référence d'idempotence, contrat du port), et la
 * seconde écriture échoue au lieu d'écraser la première. L'appel au prestataire de paiement a lieu dans la transaction,
 * sans aucun verrou tenu : seule la mise à jour finale verrouille la ligne, jusqu'à la validation.
 */
@Service
@Transactional
public class TransmettreReglementService implements TransmettreReglementUseCase {

    private final LoadSequestrePort loadSequestrePort;
    private final SaveSequestrePort saveSequestrePort;
    private final ReglementSequestrePort reglementSequestrePort;
    private final Clock horloge;

    public TransmettreReglementService(LoadSequestrePort loadSequestrePort, SaveSequestrePort saveSequestrePort,
                                       ReglementSequestrePort reglementSequestrePort, Clock horloge) {
        this.loadSequestrePort = loadSequestrePort;
        this.saveSequestrePort = saveSequestrePort;
        this.reglementSequestrePort = reglementSequestrePort;
        this.horloge = horloge;
    }

    @Override
    public Resultat execute(UUID sequestreId) {
        Sequestre regle = loadSequestrePort.findById(sequestreId).orElseThrow(SequestreIntrouvableException::new);
        if (regle.getReglement() == null) {
            throw new IllegalStateException("Le séquestre " + sequestreId + " n'a pas d'ordre de règlement (" + regle.getStatut() + ")");
        }
        return switch (regle.getReglement()) {
            case TRANSMIS -> new Resultat(Issue.DEJA_TRANSMIS, regle.getReferenceReglement());
            case A_TRANSMETTRE -> switch (reglementSequestrePort.transmettre(regle.ordreDeReglement())) {
                case Transmis transmis -> {
                    saveSequestrePort.enregistrer(regle, regle.reglementTransmis(transmis.reference(), LocalDateTime.now(horloge)));
                    yield new Resultat(Issue.TRANSMIS, transmis.reference());
                }
                case Indisponible indisponible -> new Resultat(Issue.INDISPONIBLE, indisponible.raison());
            };
        };
    }
}

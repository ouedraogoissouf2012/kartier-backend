package com.kartier.application.service;

import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.litige.Litige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Ouverture d'un litige (#9). Les règles (qui, sur quelle demande, quand, avec quel motif) appartiennent au domaine :
 * {@link Litige#ouvrir}. Ici : verrouiller la demande, lire ses litiges, appliquer, enregistrer, prévenir la partie mise
 * en cause.
 *
 * <p>La demande est verrouillée jusqu'à la fin de la transaction ({@code SELECT … FOR UPDATE}), comme pour un
 * changement de statut ({@code UpdateDemandeStatutService}) :
 * <ul>
 *   <li>deux ouvertures simultanées s'exécutent l'une après l'autre, la seconde voit la première et reçoit 409 ;</li>
 *   <li>une clôture simultanée de la demande est vue : le délai de signalement part de la clôture réelle ;</li>
 *   <li>l'escrow (#5) prendra le même verrou avant de libérer des fonds : aucun litige ne peut s'ouvrir entre sa
 *       lecture de {@link com.kartier.domain.model.litige.SituationLitigieuse} et le mouvement de fonds.</li>
 * </ul>
 * L'index unique de V19 reste le dernier rempart si un chemin d'écriture oubliait ce verrou.
 */
@Service
@Transactional
public class OuvrirLitigeService implements OuvrirLitigeUseCase {

    private final LockDemandePort lockDemandePort;
    private final LoadLitigePort loadLitigePort;
    private final SaveLitigePort saveLitigePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public OuvrirLitigeService(LockDemandePort lockDemandePort, LoadLitigePort loadLitigePort,
                               SaveLitigePort saveLitigePort, NotificationPort notificationPort, Clock horloge) {
        this.lockDemandePort = lockDemandePort;
        this.loadLitigePort = loadLitigePort;
        this.saveLitigePort = saveLitigePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Litige execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Demande demande = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(AccesLitigeRefuseException::demandeInaccessible);

        Litige nouveau = Litige.ouvrir(demande, loadLitigePort.findByDemandeId(demande.getId()), command.auteurId(),
            command.motif(), command.description(), maintenant);
        Litige enregistre = saveLitigePort.ajouter(nouveau);

        // Litige.ouvrir a garanti l'existence de l'autre partie.
        notificationPort.send(new Notification(enregistre.defendeurId(demande).orElseThrow(), "Litige ouvert",
            "Un litige a été ouvert sur la demande « " + demande.getTitre() + " » (" + enregistre.getMotif().libelle()
                + "). Répondez à l'autre partie, ou demandez la médiation de Kartier."));
        return enregistre;
    }
}

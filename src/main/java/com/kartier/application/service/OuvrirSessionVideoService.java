package com.kartier.application.service;

import com.kartier.application.port.in.OuvrirSessionVideoUseCase;
import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveSessionVideoPort;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.video.SessionVideo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ouverture d'une consultation vidéo sur une demande (#40, ADR 0019). Les règles de la session appartiennent au
 * domaine ({@link SessionVideo#proposer}) ; ici : contrôler que l'appelant participe à la demande, que la demande est
 * encore active, qu'aucune session n'y est déjà vivante, enregistrer, puis prévenir l'autre participant.
 *
 * <p>La demande est verrouillée jusqu'à la fin de la transaction ({@code SELECT … FOR UPDATE}), comme à l'ouverture
 * d'un litige ({@code OuvrirLitigeService}, #9) : deux ouvertures simultanées s'exécutent l'une après l'autre, et la
 * seconde voit la session de la première. C'est ce verrou, et lui seul, qui garantit « une session vivante à la
 * fois » : le prédicat dépend de l'heure courante (une proposition sans réponse expire), qu'aucun index ne connaît.
 * V30 en garde néanmoins la part qui s'exprime en SQL — au plus une session EN_COURS par demande, une session
 * rejointe n'expirant jamais.
 */
@Service
@Transactional
public class OuvrirSessionVideoService implements OuvrirSessionVideoUseCase {

    private final LockDemandePort lockDemandePort;
    private final LoadSessionVideoPort loadSessionVideoPort;
    private final SaveSessionVideoPort saveSessionVideoPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public OuvrirSessionVideoService(LockDemandePort lockDemandePort, LoadSessionVideoPort loadSessionVideoPort,
                                     SaveSessionVideoPort saveSessionVideoPort, NotificationPort notificationPort,
                                     Clock horloge) {
        this.lockDemandePort = lockDemandePort;
        this.loadSessionVideoPort = loadSessionVideoPort;
        this.saveSessionVideoPort = saveSessionVideoPort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public SessionVideo execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Demande demande = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(AccesSessionVideoRefuseException::reserveeAuxParticipantsDeLaDemande);
        ParticipantDemande role = demande.participant(command.userId())
            .orElseThrow(AccesSessionVideoRefuseException::reserveeAuxParticipantsDeLaDemande);

        exigerDemandeActive(demande);
        if (loadSessionVideoPort.findOuverteByDemandeId(demande.getId(), maintenant).isPresent()) {
            throw ConflitSessionVideoException.sessionDejaOuverte();
        }

        UUID destinataireId = autreParticipant(demande, role, command.userId());
        SessionVideo enregistree = saveSessionVideoPort.ouvrir(
            SessionVideo.proposer(demande.getId(), command.userId(), destinataireId, maintenant));

        notificationPort.send(new Notification(destinataireId, "Consultation vidéo",
            "Vous êtes invité à une consultation vidéo pour la demande « " + demande.getTitre()
                + " ». Elle expire sans réponse sous " + SessionVideo.DELAI_DE_REPONSE.toMinutes() + " minutes."));
        return enregistree;
    }

    /**
     * Une demande close n'a plus de devis à établir : la consultation n'aurait pas d'objet. Le refus est le même
     * 409 que pour une session déjà ouverte.
     */
    private static void exigerDemandeActive(Demande demande) {
        if (demande.getStatut() != StatutDemande.OUVERTE && demande.getStatut() != StatutDemande.EN_COURS) {
            throw ConflitSessionVideoException.demandeClose(demande.getStatut());
        }
    }

    /**
     * L'autre partie de la demande, celle qu'on invite. Deux cas n'en donnent aucune, et tous deux se refusent ici
     * plutôt que de laisser éclater le domaine en erreur technique :
     * <ul>
     *   <li>une demande sans prestataire assigné : personne à appeler ;</li>
     *   <li>une demande dont le client est aussi le prestataire : {@code Demande#participant} ne reconnaît alors que
     *       les droits du client (moindre privilège, #21), et « l'autre » partie serait l'appelant lui-même.</li>
     * </ul>
     */
    private static UUID autreParticipant(Demande demande, ParticipantDemande role, UUID appelantId) {
        UUID autre = role == ParticipantDemande.CLIENT ? demande.getPrestataireId() : demande.getClientId();
        if (autre == null || autre.equals(appelantId)) {
            throw ConflitSessionVideoException.aucunAutreParticipant();
        }
        return autre;
    }
}

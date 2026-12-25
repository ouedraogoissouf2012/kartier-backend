package com.kartier.application.service;

import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.application.port.out.LoadEvaluationsDemandePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveEvaluationPort;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.RevueDemande;
import com.kartier.domain.model.SoumissionEvaluation;
import com.kartier.domain.model.VueRevue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Note d'un participant sur une demande terminée, en double aveugle (#7, #25). Les règles appartiennent au domaine
 * ({@link RevueDemande#soumettre}) ; ici : verrouiller la demande, appliquer, enregistrer, prévenir.
 *
 * <p>La demande est verrouillée jusqu'à la fin de la transaction : si client et prestataire notent au même
 * instant, la seconde soumission attend la première, la voit, et révèle les deux notes. Sans ce verrou, chacune
 * se croirait la première et les deux notes resteraient cachées jusqu'à l'échéance.
 */
@Service
@Transactional
public class SubmitEvaluationService implements SubmitEvaluationUseCase {

    private final LockDemandePort lockDemandePort;
    private final LoadEvaluationsDemandePort loadEvaluationsDemandePort;
    private final SaveEvaluationPort saveEvaluationPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public SubmitEvaluationService(LockDemandePort lockDemandePort,
                                   LoadEvaluationsDemandePort loadEvaluationsDemandePort,
                                   SaveEvaluationPort saveEvaluationPort,
                                   NotificationPort notificationPort,
                                   Clock horloge) {
        this.lockDemandePort = lockDemandePort;
        this.loadEvaluationsDemandePort = loadEvaluationsDemandePort;
        this.saveEvaluationPort = saveEvaluationPort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public VueRevue execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Demande demande = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(() -> new DemandeIntrouvableException(command.demandeId()));
        RevueDemande revue = new RevueDemande(demande, loadEvaluationsDemandePort.findByDemandeId(demande.getId()));

        SoumissionEvaluation soumission = revue.soumettre(command.evaluateurId(), command.note(), command.commentaire(), maintenant);

        List<Evaluation> apres = new ArrayList<>();
        apres.add(saveEvaluationPort.enregistrer(soumission.nouvelle()));
        soumission.autreRevelee().ifPresent(autre -> {
            saveEvaluationPort.reveler(autre.getId(), autre.getRevealedAt());
            notifierLaRevelation(autre, demande);
            apres.add(autre);
        });
        return new RevueDemande(demande, apres).vuePour(command.evaluateurId(), maintenant);
    }

    /** L'auteur de la première note apprend que les deux notes sont visibles ; rien n'est dit avant (double aveugle). */
    private void notifierLaRevelation(Evaluation premiere, Demande demande) {
        notificationPort.send(new Notification(premiere.getEvaluateurId(), "Évaluations révélées",
            "Les deux évaluations de la demande « " + demande.getTitre() + " » sont visibles"));
    }
}

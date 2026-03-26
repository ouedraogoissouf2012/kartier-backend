package com.kartier.application.service;

import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.ProfilePort;
import com.kartier.domain.model.Evaluation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SubmitEvaluationService implements SubmitEvaluationUseCase {

    private final ProfilePort profilePort;
    private final LoadUserPort loadUserPort;

    public SubmitEvaluationService(ProfilePort profilePort, LoadUserPort loadUserPort) {
        this.profilePort = profilePort;
        this.loadUserPort = loadUserPort;
    }

    @Override
    public Evaluation execute(Command command) {
        if (command.note() < 1 || command.note() > 5) {
            throw new IllegalArgumentException("La note doit être entre 1 et 5");
        }

        String evaluateurNom = loadUserPort.findById(command.evaluateurId())
            .map(u -> u.getNom()).orElse("Inconnu");

        Evaluation evaluation = Evaluation.builder()
            .evaluateurId(command.evaluateurId())
            .evaluateurNom(evaluateurNom)
            .evalueId(command.evalueId())
            .demandeId(command.demandeId())
            .note(command.note())
            .commentaire(command.commentaire())
            .build();

        return profilePort.saveEvaluation(evaluation);
    }
}

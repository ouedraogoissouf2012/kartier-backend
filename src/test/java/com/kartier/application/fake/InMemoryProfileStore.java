package com.kartier.application.fake;

import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.ProfilePort;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@link ProfilePort} et {@link LoadStatistiquesEvaluationsPort} en mémoire (substitut LSP de
 * {@code ProfilePersistenceAdapter} et {@code StatistiquesEvaluationsPersistenceAdapter}), sur les mêmes
 * évaluations : une évaluation enregistrée compte aussitôt dans les statistiques. Comme la requête réelle
 * {@code AVG}, la note moyenne vaut {@code null} quand il n'y a aucune évaluation, alors que le cumul vaut
 * 0 évaluation pour une somme de 0 ; un quartier inconnu se nomme « Quartier inconnu ».
 */
public class InMemoryProfileStore implements ProfilePort, LoadStatistiquesEvaluationsPort {

    private final List<ServiceOffert> services = new ArrayList<>();
    private final List<Evaluation> evaluations = new ArrayList<>();
    private final Map<UUID, String> quartiers = new HashMap<>();
    private final List<Evaluation> enregistrees = new ArrayList<>();

    public void existe(ServiceOffert service) {
        services.add(service);
    }

    public void existe(Evaluation evaluation) {
        evaluations.add(evaluation);
    }

    public void quartier(UUID quartierId, String nomComplet) {
        quartiers.put(quartierId, nomComplet);
    }

    @Override
    public List<ServiceOffert> findServicesByPrestataire(UUID prestataireId) {
        return services.stream().filter(s -> prestataireId.equals(s.getPrestataireId())).toList();
    }

    @Override
    public List<Evaluation> findEvaluationsByEvalue(UUID evalueId) {
        return evaluations.stream().filter(e -> evalueId.equals(e.getEvalueId())).toList();
    }

    @Override
    public Evaluation saveEvaluation(Evaluation evaluation) {
        Evaluation persistee = Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(evaluation.getDemandeId())
            .evaluateurId(evaluation.getEvaluateurId())
            .evaluateurNom(evaluation.getEvaluateurNom())
            .evalueId(evaluation.getEvalueId())
            .note(evaluation.getNote())
            .commentaire(evaluation.getCommentaire())
            .build();
        evaluations.add(persistee);
        enregistrees.add(persistee);
        return persistee;
    }

    @Override
    public Double findNoteMoyenne(UUID evalueId) {
        List<Evaluation> siennes = findEvaluationsByEvalue(evalueId);
        return siennes.isEmpty() ? null : siennes.stream().mapToInt(Evaluation::getNote).average().orElseThrow();
    }

    @Override
    public long countEvaluations(UUID evalueId) {
        return findEvaluationsByEvalue(evalueId).size();
    }

    @Override
    public String findQuartierNom(UUID quartierId) {
        return quartiers.getOrDefault(quartierId, "Quartier inconnu");
    }

    @Override
    public StatistiquesEvaluations loadRecuesPar(UUID evalueId) {
        List<Evaluation> siennes = findEvaluationsByEvalue(evalueId);
        return new StatistiquesEvaluations(siennes.size(), siennes.stream().mapToLong(Evaluation::getNote).sum());
    }

    /** Évaluations reçues par {@link #saveEvaluation}. */
    public List<Evaluation> enregistrees() {
        return List.copyOf(enregistrees);
    }
}

package com.kartier.application.fake;

import com.kartier.application.port.out.LoadEvaluationsDemandePort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsParLotPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.ProfilePort;
import com.kartier.application.port.out.SaveEvaluationPort;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@link ProfilePort}, {@link LoadStatistiquesEvaluationsPort}, {@link LoadStatistiquesEvaluationsParLotPort},
 * {@link LoadEvaluationsDemandePort} et {@link SaveEvaluationPort} en mémoire (substitut LSP de {@code ProfilePersistenceAdapter},
 * {@code StatistiquesEvaluationsPersistenceAdapter} et {@code EvaluationPersistenceAdapter}), sur les mêmes
 * évaluations : une évaluation enregistrée par la revue compte dans le profil et les statistiques dès qu'elle
 * est révélée.
 *
 * <p>Comme les requêtes réelles :
 * <ul>
 *   <li>le profil et les statistiques ne voient que les évaluations dont {@code revealedAt <= instant} ; la
 *       comparaison est écrite ici, indépendamment de {@code Evaluation.estRevelee}, pour qu'un défaut du domaine
 *       ne se recopie pas dans le substitut ;</li>
 *   <li>la note moyenne vaut {@code null} quand aucune évaluation n'est visible, le cumul 0 évaluation pour une
 *       somme de 0 ; un quartier inconnu se nomme « Quartier inconnu » ;</li>
 *   <li>la lecture par lot rend une entrée par évalué demandé, avec le même filtre de révélation ; chaque lot reçu
 *       est enregistré (garde contre les lectures une à une, #13) ;</li>
 *   <li>une seconde évaluation du même évaluateur sur la même demande viole l'unicité
 *       {@code (demande_id, evaluateur_id)} : {@link ConflitEvaluationException} ;</li>
 *   <li>révéler une évaluation inexistante est une erreur.</li>
 * </ul>
 */
public class InMemoryProfileStore implements ProfilePort, LoadStatistiquesEvaluationsPort,
    LoadStatistiquesEvaluationsParLotPort, LoadEvaluationsDemandePort, SaveEvaluationPort {

    private final List<ServiceOffert> services = new ArrayList<>();
    private final List<Evaluation> evaluations = new ArrayList<>();
    private final Map<UUID, String> quartiers = new HashMap<>();
    private final List<Evaluation> enregistrees = new ArrayList<>();
    private final List<Revelation> revelations = new ArrayList<>();
    private final List<LotStatistiques> lotsStatistiques = new ArrayList<>();

    /** Appel reçu par {@link #reveler}. */
    public record Revelation(UUID evaluationId, LocalDateTime instant) {}

    /** Appel reçu par {@link #loadReveleesRecuesParLot}. */
    public record LotStatistiques(Set<UUID> evalueIds, LocalDateTime instant) {}

    public void existe(ServiceOffert service) {
        services.add(service);
    }

    public void existe(Evaluation evaluation) {
        evaluations.add(evaluation);
    }

    public void quartier(UUID quartierId, String nomComplet) {
        quartiers.put(quartierId, nomComplet);
    }

    // ---- ProfilePort ----

    @Override
    public List<ServiceOffert> findServicesByPrestataire(UUID prestataireId) {
        return services.stream().filter(s -> prestataireId.equals(s.getPrestataireId())).toList();
    }

    @Override
    public List<Evaluation> findEvaluationsReveleesByEvalue(UUID evalueId, LocalDateTime instant) {
        return reveleesRecues(evalueId, instant).stream()
            .sorted(Comparator.comparing(Evaluation::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
            .toList();
    }

    @Override
    public Double findNoteMoyenneRevelee(UUID evalueId, LocalDateTime instant) {
        List<Evaluation> siennes = reveleesRecues(evalueId, instant);
        return siennes.isEmpty() ? null : siennes.stream().mapToInt(Evaluation::getNote).average().orElseThrow();
    }

    @Override
    public long countEvaluationsRevelees(UUID evalueId, LocalDateTime instant) {
        return reveleesRecues(evalueId, instant).size();
    }

    @Override
    public String findQuartierNom(UUID quartierId) {
        return quartiers.getOrDefault(quartierId, "Quartier inconnu");
    }

    // ---- LoadStatistiquesEvaluationsPort ----

    @Override
    public StatistiquesEvaluations loadReveleesRecuesPar(UUID evalueId, LocalDateTime instant) {
        List<Evaluation> siennes = reveleesRecues(evalueId, instant);
        return new StatistiquesEvaluations(siennes.size(), siennes.stream().mapToLong(Evaluation::getNote).sum());
    }

    // ---- LoadStatistiquesEvaluationsParLotPort ----

    @Override
    public Map<UUID, StatistiquesEvaluations> loadReveleesRecuesParLot(Set<UUID> evalueIds, LocalDateTime instant) {
        lotsStatistiques.add(new LotStatistiques(Set.copyOf(evalueIds), instant));
        Map<UUID, StatistiquesEvaluations> parEvalue = new LinkedHashMap<>();
        for (UUID evalueId : evalueIds) {
            parEvalue.put(evalueId, loadReveleesRecuesPar(evalueId, instant));
        }
        return parEvalue;
    }

    // ---- LoadEvaluationsDemandePort ----

    @Override
    public List<Evaluation> findByDemandeId(UUID demandeId) {
        return evaluations.stream().filter(e -> demandeId.equals(e.getDemandeId())).toList();
    }

    // ---- SaveEvaluationPort ----

    @Override
    public Evaluation enregistrer(Evaluation evaluation) {
        boolean doublon = evaluations.stream().anyMatch(e ->
            evaluation.getDemandeId().equals(e.getDemandeId()) && evaluation.getEvaluateurId().equals(e.getEvaluateurId()));
        if (doublon) {
            throw new ConflitEvaluationException(ConflitEvaluationException.Motif.DEJA_SOUMISE);
        }
        Evaluation persistee = evaluation.toBuilder().id(UUID.randomUUID()).build();
        evaluations.add(persistee);
        enregistrees.add(persistee);
        return persistee;
    }

    @Override
    public void reveler(UUID evaluationId, LocalDateTime instant) {
        int index = indexDe(evaluationId);
        evaluations.set(index, evaluations.get(index).toBuilder().revealedAt(instant).build());
        revelations.add(new Revelation(evaluationId, instant));
    }

    // ---- Observations des tests ----

    /** Évaluations reçues par {@link #enregistrer}, avec leur identifiant attribué. */
    public List<Evaluation> enregistrees() {
        return List.copyOf(enregistrees);
    }

    /** Appels à {@link #reveler}, dans l'ordre. */
    public List<Revelation> revelations() {
        return List.copyOf(revelations);
    }

    /** Appels à {@link #loadReveleesRecuesParLot}, dans l'ordre. */
    public List<LotStatistiques> lotsStatistiques() {
        return List.copyOf(lotsStatistiques);
    }

    /** État actuel de toutes les évaluations, révélées ou non. */
    public List<Evaluation> toutes() {
        return List.copyOf(evaluations);
    }

    private List<Evaluation> reveleesRecues(UUID evalueId, LocalDateTime instant) {
        return evaluations.stream()
            .filter(e -> evalueId.equals(e.getEvalueId()))
            .filter(e -> e.getRevealedAt() != null && e.getRevealedAt().compareTo(instant) <= 0)
            .toList();
    }

    private int indexDe(UUID evaluationId) {
        for (int i = 0; i < evaluations.size(); i++) {
            if (evaluationId.equals(evaluations.get(i).getId())) {
                return i;
            }
        }
        throw new IllegalStateException("Aucune évaluation " + evaluationId + " à révéler");
    }
}

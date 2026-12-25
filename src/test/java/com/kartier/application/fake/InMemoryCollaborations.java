package com.kartier.application.fake;

import com.kartier.application.port.out.LoadCollaborationsPort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.CriteresMatching;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@link LoadCollaborationsPort} en mémoire (substitut LSP de {@code CollaborationsPersistenceAdapter}), lu sur les
 * demandes et les évaluations des autres substituts. Comme la requête réelle : une collaboration réussie est une demande
 * TERMINEE entre ce client et ce prestataire, que le client n'a pas notée sous
 * {@link CriteresMatching#NOTE_SATISFAISANTE_MIN} — sa propre note, révélée ou non. Une entrée par prestataire demandé
 * (0 sans collaboration). Les lots reçus sont enregistrés.
 */
public class InMemoryCollaborations implements LoadCollaborationsPort {

    /** Appel reçu par {@link #compterReussies}. */
    public record Lot(UUID clientId, Set<UUID> prestataireIds) {}

    private final InMemoryDemandeStore demandes;
    private final InMemoryProfileStore evaluations;
    private final List<Lot> lots = new ArrayList<>();

    public InMemoryCollaborations(InMemoryDemandeStore demandes, InMemoryProfileStore evaluations) {
        this.demandes = demandes;
        this.evaluations = evaluations;
    }

    @Override
    public Map<UUID, Long> compterReussies(UUID clientId, Set<UUID> prestataireIds) {
        lots.add(new Lot(clientId, Set.copyOf(prestataireIds)));
        Map<UUID, Long> parPrestataire = new LinkedHashMap<>();
        for (UUID prestataire : prestataireIds) {
            parPrestataire.put(prestataire, demandes.findByClientId(clientId).stream()
                .filter(d -> prestataire.equals(d.getPrestataireId()))
                .filter(d -> d.getStatut() == StatutDemande.TERMINEE)
                .filter(d -> !malNoteeParLeClient(d, clientId))
                .count());
        }
        return parPrestataire;
    }

    private boolean malNoteeParLeClient(Demande demande, UUID clientId) {
        return evaluations.toutes().stream()
            .filter((Evaluation e) -> demande.getId().equals(e.getDemandeId()) && clientId.equals(e.getEvaluateurId()))
            .anyMatch(e -> e.getNote() < CriteresMatching.NOTE_SATISFAISANTE_MIN);
    }

    /** Lots reçus, dans l'ordre. */
    public List<Lot> lots() {
        return List.copyOf(lots);
    }
}

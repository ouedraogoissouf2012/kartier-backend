package com.kartier.application.fake;

import com.kartier.application.port.out.EffacerPositionSuiviPort;
import com.kartier.application.port.out.LoadPositionSuiviPort;
import com.kartier.application.port.out.SavePositionSuiviPort;
import com.kartier.domain.model.PositionSuivi;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports des positions de suivi (substitut LSP de {@code PositionSuiviPersistenceAdapter}) :
 * comme la table {@code positions_suivi}, au plus une position par demande, la dernière enregistrée remplaçant la
 * précédente. Les écritures sont enregistrées pour être vérifiées.
 */
public class InMemoryPositionSuiviStore implements LoadPositionSuiviPort, SavePositionSuiviPort, EffacerPositionSuiviPort {

    private final Map<UUID, PositionSuivi> positions = new LinkedHashMap<>();
    private final List<PositionSuivi> enregistrements = new ArrayList<>();
    private final List<UUID> effacements = new ArrayList<>();
    private final List<LocalDateTime> purges = new ArrayList<>();
    private RuntimeException echecAuProchainEnregistrement;

    @Override
    public Optional<PositionSuivi> findByDemandeId(UUID demandeId) {
        return Optional.ofNullable(positions.get(demandeId));
    }

    @Override
    public void enregistrer(PositionSuivi position) {
        if (echecAuProchainEnregistrement != null) {
            RuntimeException echec = echecAuProchainEnregistrement;
            echecAuProchainEnregistrement = null;
            throw echec;
        }
        positions.put(position.demandeId(), position);
        enregistrements.add(position);
    }

    @Override
    public void effacer(UUID demandeId) {
        positions.remove(demandeId);
        effacements.add(demandeId);
    }

    @Override
    public int effacerRecuesJusquA(LocalDateTime limite) {
        purges.add(limite);
        List<UUID> expirees = positions.values().stream()
            .filter(position -> !position.recueLe().isAfter(limite))
            .map(PositionSuivi::demandeId)
            .toList();
        expirees.forEach(positions::remove);
        return expirees.size();
    }

    /** Ajoute une position existante sans passer par {@link #enregistrer} (arrange des tests). */
    public void existe(PositionSuivi position) {
        positions.put(position.demandeId(), position);
    }

    /** Fait échouer le prochain appel à {@link #enregistrer} avec l'exception donnée. */
    public void echouerAuProchainEnregistrement(RuntimeException echec) {
        this.echecAuProchainEnregistrement = echec;
    }

    /** Positions reçues par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<PositionSuivi> enregistrements() {
        return List.copyOf(enregistrements);
    }

    /** Demandes reçues par {@link #effacer}, dans l'ordre d'appel. */
    public List<UUID> effacements() {
        return List.copyOf(effacements);
    }

    /** Limites reçues par {@link #effacerRecuesJusquA}, dans l'ordre d'appel. */
    public List<LocalDateTime> purges() {
        return List.copyOf(purges);
    }

    /** Toutes les positions actuellement stockées. */
    public List<PositionSuivi> toutes() {
        return List.copyOf(positions.values());
    }
}

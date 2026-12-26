package com.kartier.application.fake;

import com.kartier.application.port.out.LoadDemandesRecuesParStatutPort;
import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Relevé des demandes reçues fourni tel quel (substitut de {@code DemandesRecuesParStatutPersistenceAdapter}) : celui réglé
 * par le test, quels que soient le prestataire et la fenêtre. Les règles du relevé (demandes adressées au prestataire, reçues
 * dans la fenêtre, statut actuel, devis accepté) sont celles de la requête, vérifiées sur PostgreSQL par
 * {@code DemandesRecuesParStatutPersistenceAdapterIT}. Chaque appel est enregistré, pour vérifier ce qui a été demandé.
 */
public class InMemoryDemandesRecuesParStatut implements LoadDemandesRecuesParStatutPort {

    /** Un appel reçu : le prestataire et la fenêtre. */
    public record Appel(UUID prestataireId, FenetreStatistiques fenetre) {
    }

    private final List<Appel> appels = new ArrayList<>();
    private List<DemandesParStatut> releve = List.of();

    @Override
    public List<DemandesParStatut> loadPourPrestataire(UUID prestataireId, FenetreStatistiques fenetre) {
        appels.add(new Appel(prestataireId, fenetre));
        return releve;
    }

    public void releve(List<DemandesParStatut> releve) {
        this.releve = List.copyOf(Objects.requireNonNull(releve, "releve"));
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}

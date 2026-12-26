package com.kartier.application.port.in;

import com.kartier.domain.model.statistiques.PeriodeStatistiques;
import com.kartier.domain.model.statistiques.StatistiquesPrestataire;

import java.util.Objects;
import java.util.UUID;

/**
 * Statistiques d'activité du prestataire connecté (#27, ADR 0008) : ses demandes reçues pendant une période qui finit à
 * l'instant du calcul, comptées par statut, avec son taux d'acceptation et le montant des devis acceptés par ses clients.
 * Définitions : {@link StatistiquesPrestataire}.
 */
public interface GetStatistiquesPrestataireUseCase {

    /**
     * @param prestataireId le prestataire (sujet du jeton) : seules ses propres demandes sont lues
     * @param periode       la période demandée
     */
    record Query(UUID prestataireId, PeriodeStatistiques periode) {
        public Query {
            Objects.requireNonNull(prestataireId, "prestataireId");
            Objects.requireNonNull(periode, "periode");
        }
    }

    StatistiquesPrestataire execute(Query query);
}

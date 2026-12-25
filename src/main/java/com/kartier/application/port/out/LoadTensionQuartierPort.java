package com.kartier.application.port.out;

import com.kartier.domain.model.surge.TensionQuartier;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Offre et demande d'un quartier pour le surge pricing (#14), comptées en <b>une seule requête d'agrégation</b>, avec
 * les règles de {@link TensionQuartier} : demandes OUVERTE créées dans [{@code debut}, {@code fin}] (bornes incluses),
 * localisées et rattachées au quartier par la règle de la zone la plus proche ; prestataires actifs du quartier ayant au
 * moins un service disponible.
 */
public interface LoadTensionQuartierPort {

    /** La tension du quartier ; vide si aucun quartier ne porte cet identifiant. */
    Optional<TensionQuartier> loadPour(UUID quartierId, LocalDateTime debut, LocalDateTime fin);
}

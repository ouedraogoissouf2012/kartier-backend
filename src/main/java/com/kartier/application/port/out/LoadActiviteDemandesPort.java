package com.kartier.application.port.out;

import com.kartier.domain.model.matching.ActiviteDemandes;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Demandes de plusieurs prestataires, comptées par statut en une seule requête d'agrégation, quel que soit leur nombre
 * (recherche classée, #13).
 */
public interface LoadActiviteDemandesPort {

    /**
     * Pour chaque prestataire demandé, et pour lui seul, tous clients confondus : ses demandes terminées, annulées et en
     * cours. Une entrée par identifiant demandé : {@link ActiviteDemandes#AUCUNE} pour qui n'en a aucune.
     */
    Map<UUID, ActiviteDemandes> loadPourPrestataires(Set<UUID> prestataireIds);
}

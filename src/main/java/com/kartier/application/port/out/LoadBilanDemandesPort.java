package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.BilanDemandes;

import java.util.UUID;

/** Demandes clôturées d'un prestataire, comptées en une seule requête d'agrégation. */
public interface LoadBilanDemandesPort {

    /** Nombre de ses demandes terminées et de ses demandes annulées ; 0 et 0 s'il n'en a aucune. */
    BilanDemandes loadPourPrestataire(UUID prestataireId);
}

package com.kartier.application.port.in;

import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;

import java.util.UUID;

public interface CreateDemandeUseCase {

    /**
     * @param clientId      l'appelant (sujet du jeton)
     * @param prestataireId le prestataire visé ; {@code null} pour une demande adressée à personne
     */
    record Command(
        UUID clientId,
        UUID prestataireId,
        CategorieService categorie,
        String titre,
        String description,
        String adresse,
        Double latitude,
        Double longitude
    ) {}

    /**
     * Enregistre la demande au statut {@code OUVERTE} et notifie le prestataire visé.
     *
     * @throws AccesDemandeRefuseException si l'appelant n'est pas un client actif en base, ou si le prestataire visé n'est
     *                                     pas un prestataire actif en base (#24)
     */
    Demande execute(Command command);
}

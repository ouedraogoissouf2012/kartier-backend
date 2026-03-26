package com.kartier.application.port.in;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;

import java.util.UUID;

public interface CreateDemandeUseCase {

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

    Demande execute(Command command);
}

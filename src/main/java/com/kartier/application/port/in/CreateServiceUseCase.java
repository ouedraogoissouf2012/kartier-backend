package com.kartier.application.port.in;

import com.kartier.domain.exception.AccesServiceRefuseException;
import com.kartier.domain.exception.TarifInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;

import java.math.BigDecimal;
import java.util.UUID;

public interface CreateServiceUseCase {

    /**
     * @param prestataireId l'appelant (sujet du jeton)
     * @param tarif         tarif saisi, en francs CFA ; {@code null} : prix à discuter
     */
    record Command(
        UUID prestataireId,
        CategorieService categorie,
        String titre,
        String description,
        BigDecimal tarif
    ) {}

    /**
     * Enregistre le service, disponible.
     *
     * @throws AccesServiceRefuseException si l'appelant n'est pas un prestataire actif en base (#24)
     * @throws TarifInvalideException      si le tarif n'est pas un nombre entier de francs CFA de 1 à 10 000 000 (#33)
     */
    ServiceOffert execute(Command command);
}

package com.kartier.application.port.in;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;

import java.math.BigDecimal;
import java.util.UUID;

public interface CreateServiceUseCase {

    record Command(
        UUID prestataireId,
        CategorieService categorie,
        String titre,
        String description,
        BigDecimal tarif
    ) {}

    ServiceOffert execute(Command command);
}

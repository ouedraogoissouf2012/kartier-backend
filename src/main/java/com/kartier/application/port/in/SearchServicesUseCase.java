package com.kartier.application.port.in;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;

import java.util.List;

public interface SearchServicesUseCase {

    record Query(
        double latitude,
        double longitude,
        double rayonKm,
        CategorieService categorie  // null = toutes catégories
    ) {}

    List<ServiceOffert> execute(Query query);
}

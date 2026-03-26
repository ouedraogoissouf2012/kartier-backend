package com.kartier.application.port.out;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;

import java.util.List;

public interface LoadServicePort {
    List<ServiceOffert> findNearby(
        double latitude,
        double longitude,
        double rayonKm,
        CategorieService categorie
    );
}

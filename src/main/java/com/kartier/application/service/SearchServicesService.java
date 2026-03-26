package com.kartier.application.service;

import com.kartier.application.port.in.SearchServicesUseCase;
import com.kartier.application.port.out.LoadServicePort;
import com.kartier.domain.model.ServiceOffert;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class SearchServicesService implements SearchServicesUseCase {

    private final LoadServicePort loadServicePort;

    public SearchServicesService(LoadServicePort loadServicePort) {
        this.loadServicePort = loadServicePort;
    }

    @Override
    public List<ServiceOffert> execute(Query query) {
        double rayon = query.rayonKm() <= 0 ? 5.0 : query.rayonKm();
        return loadServicePort.findNearby(
            query.latitude(),
            query.longitude(),
            rayon,
            query.categorie()
        );
    }
}

package com.kartier.application.service;

import com.kartier.application.port.in.GetStatistiquesPlateformeUseCase;
import com.kartier.application.port.out.LoadStatistiquesPlateformePort;
import com.kartier.domain.model.StatistiquesPlateforme;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetStatistiquesPlateformeService implements GetStatistiquesPlateformeUseCase {

    private final LoadStatistiquesPlateformePort loadStatistiquesPlateformePort;

    public GetStatistiquesPlateformeService(LoadStatistiquesPlateformePort loadStatistiquesPlateformePort) {
        this.loadStatistiquesPlateformePort = loadStatistiquesPlateformePort;
    }

    @Override
    public StatistiquesPlateforme execute() {
        return loadStatistiquesPlateformePort.load();
    }
}

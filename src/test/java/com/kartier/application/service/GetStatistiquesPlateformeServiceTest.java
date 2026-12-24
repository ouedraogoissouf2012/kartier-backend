package com.kartier.application.service;

import com.kartier.domain.model.StatistiquesPlateforme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GetStatistiquesPlateformeServiceTest {

    @Test
    @DisplayName("renvoie les statistiques chargées par le port, sans les modifier")
    void renvoieLesStatistiquesDuPort() {
        StatistiquesPlateforme stats = new StatistiquesPlateforme(12, 5, 6, 9, 30);
        GetStatistiquesPlateformeService service = new GetStatistiquesPlateformeService(() -> stats);

        assertThat(service.execute()).isEqualTo(new StatistiquesPlateforme(12, 5, 6, 9, 30));
    }
}

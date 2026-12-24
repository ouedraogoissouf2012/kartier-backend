package com.kartier.application.service;

import com.kartier.application.fake.InMemoryServiceStore;
import com.kartier.application.port.in.CreateServiceUseCase.Command;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreateServiceServiceTest {

    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryServiceStore services;
    private CreateServiceService service;

    @BeforeEach
    void setUp() {
        services = new InMemoryServiceStore();
        service = new CreateServiceService(services);
    }

    @Test
    @DisplayName("le service est enregistré disponible, avec les données de la commande")
    void enregistreUnServiceDisponible() {
        service.execute(commande());

        assertThat(services.enregistres()).singleElement().satisfies(s -> {
            assertThat(s.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(s.getCategorie()).isEqualTo(CategorieService.PLOMBERIE);
            assertThat(s.getTitre()).isEqualTo("Réparation de fuite");
            assertThat(s.getDescription()).isEqualTo("Intervention sous 24 h");
            assertThat(s.getTarif()).isEqualByComparingTo("15000");
            assertThat(s.isDisponible()).isTrue();
        });
    }

    @Test
    @DisplayName("renvoie le service tel qu'enregistré, avec son identifiant")
    void renvoieLeServiceEnregistre() {
        ServiceOffert cree = service.execute(commande());

        assertThat(cree.getId()).isNotNull();
        assertThat(services.enregistres()).singleElement().isSameAs(cree);
    }

    private static Command commande() {
        return new Command(PRESTATAIRE, CategorieService.PLOMBERIE, "Réparation de fuite",
            "Intervention sous 24 h", new BigDecimal("15000"));
    }
}

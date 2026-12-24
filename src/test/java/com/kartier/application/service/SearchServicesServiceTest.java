package com.kartier.application.service;

import com.kartier.application.port.in.SearchServicesUseCase.Query;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SearchServicesServiceTest {

    private record Recherche(double latitude, double longitude, double rayonKm, CategorieService categorie) {}

    private final List<Recherche> recherches = new ArrayList<>();
    private final List<ServiceOffert> trouves = List.of(
        ServiceOffert.builder().id(UUID.randomUUID()).titre("Plombier Cocody").build());
    private SearchServicesService service;

    @BeforeEach
    void setUp() {
        service = new SearchServicesService((latitude, longitude, rayonKm, categorie) -> {
            recherches.add(new Recherche(latitude, longitude, rayonKm, categorie));
            return trouves;
        });
    }

    @Test
    @DisplayName("position, rayon et catégorie sont transmis tels quels, et le résultat est renvoyé")
    void transmetLaRecherche() {
        List<ServiceOffert> resultat = service.execute(new Query(5.35, -3.98, 12.5, CategorieService.PLOMBERIE));

        assertThat(recherches).containsExactly(new Recherche(5.35, -3.98, 12.5, CategorieService.PLOMBERIE));
        assertThat(resultat).isSameAs(trouves);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -3.0})
    @DisplayName("rayon nul ou négatif : 5 km par défaut")
    void rayonParDefaut(double rayon) {
        service.execute(new Query(5.35, -3.98, rayon, CategorieService.PLOMBERIE));

        assertThat(recherches).singleElement().extracting(Recherche::rayonKm).isEqualTo(5.0);
    }

    @Test
    @DisplayName("sans catégorie : recherche dans toutes les catégories")
    void toutesCategories() {
        service.execute(new Query(5.35, -3.98, 2.0, null));

        assertThat(recherches).singleElement().extracting(Recherche::categorie).isNull();
    }
}

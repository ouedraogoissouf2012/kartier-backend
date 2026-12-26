package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.port.in.GetDemandesRecuesUseCase.Query;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.kartier.application.service.GetDemandesClientServiceTest.demande;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetDemandesRecuesServiceTest {

    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID AUTRE_PRESTATAIRE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();

    private InMemoryDemandeStore demandes;
    private GetDemandesRecuesService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        service = new GetDemandesRecuesService(demandes);
    }

    @Test
    @DisplayName("renvoie les demandes adressées au prestataire, et seulement celles-là, la plus récente d'abord")
    void renvoieLesDemandesRecues() {
        Demande fuite = demande(CLIENT, PRESTATAIRE, "Fuite");
        Demande robinet = demande(UUID.randomUUID(), PRESTATAIRE, "Robinet");
        demandes.existe(fuite);
        demandes.existe(robinet);
        demandes.existe(demande(CLIENT, AUTRE_PRESTATAIRE, "Peinture"));
        demandes.existe(demande(CLIENT, null, "Sans prestataire"));

        assertThat(service.execute(new Query(PRESTATAIRE, Pagination.premiere())).elements()).containsExactly(robinet, fuite);
    }

    @Test
    @DisplayName("la pagination demandée est appliquée : taille, puis page suivante après le curseur (#32)")
    void pagination() {
        Demande ancienne = demande(CLIENT, PRESTATAIRE, "Ancienne");
        Demande recente = demande(CLIENT, PRESTATAIRE, "Récente");
        demandes.existe(ancienne);
        demandes.existe(recente);

        Tranche<Demande> page1 = service.execute(new Query(PRESTATAIRE, new Pagination(1, null)));
        Tranche<Demande> page2 = service.execute(new Query(PRESTATAIRE, new Pagination(1, page1.suivant())));

        assertThat(page1.elements()).containsExactly(recente);
        assertThat(page2.elements()).containsExactly(ancienne);
        assertThat(page2.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("ne renvoie pas les demandes que le prestataire a lui-même passées comme client")
    void ignoreLesDemandesPasseesCommeClient() {
        demandes.existe(demande(PRESTATAIRE, AUTRE_PRESTATAIRE, "Demande passée"));

        assertThat(service.execute(new Query(PRESTATAIRE, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("prestataire sans demande reçue : page vide")
    void aucuneDemande() {
        assertThat(service.execute(new Query(PRESTATAIRE, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("pagination obligatoire")
    void paginationObligatoire() {
        assertThatThrownBy(() -> new Query(PRESTATAIRE, null)).isInstanceOf(NullPointerException.class);
    }
}

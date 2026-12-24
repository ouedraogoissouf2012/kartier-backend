package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.domain.model.Demande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.kartier.application.service.GetDemandesClientServiceTest.demande;
import static org.assertj.core.api.Assertions.assertThat;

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
    @DisplayName("renvoie les demandes adressées au prestataire, et seulement celles-là")
    void renvoieLesDemandesRecues() {
        Demande fuite = demande(CLIENT, PRESTATAIRE, "Fuite");
        Demande robinet = demande(UUID.randomUUID(), PRESTATAIRE, "Robinet");
        demandes.existe(fuite);
        demandes.existe(robinet);
        demandes.existe(demande(CLIENT, AUTRE_PRESTATAIRE, "Peinture"));
        demandes.existe(demande(CLIENT, null, "Sans prestataire"));

        assertThat(service.execute(PRESTATAIRE)).containsExactlyInAnyOrder(fuite, robinet);
    }

    @Test
    @DisplayName("ne renvoie pas les demandes que le prestataire a lui-même passées comme client")
    void ignoreLesDemandesPasseesCommeClient() {
        demandes.existe(demande(PRESTATAIRE, AUTRE_PRESTATAIRE, "Demande passée"));

        assertThat(service.execute(PRESTATAIRE)).isEmpty();
    }

    @Test
    @DisplayName("prestataire sans demande reçue : liste vide")
    void aucuneDemande() {
        assertThat(service.execute(PRESTATAIRE)).isEmpty();
    }
}

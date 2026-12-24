package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GetDemandesClientServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID AUTRE_CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryDemandeStore demandes;
    private GetDemandesClientService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        service = new GetDemandesClientService(demandes);
    }

    @Test
    @DisplayName("renvoie les demandes passées par le client, et seulement les siennes")
    void renvoieLesDemandesDuClient() {
        Demande fuite = demande(CLIENT, PRESTATAIRE, "Fuite");
        Demande prise = demande(CLIENT, null, "Prise électrique");
        demandes.existe(fuite);
        demandes.existe(prise);
        demandes.existe(demande(AUTRE_CLIENT, PRESTATAIRE, "Peinture"));

        assertThat(service.execute(CLIENT)).containsExactlyInAnyOrder(fuite, prise);
    }

    @Test
    @DisplayName("ne renvoie pas les demandes où l'utilisateur est le prestataire")
    void ignoreLesDemandesRecues() {
        demandes.existe(demande(AUTRE_CLIENT, CLIENT, "Demande reçue"));

        assertThat(service.execute(CLIENT)).isEmpty();
    }

    @Test
    @DisplayName("client sans demande : liste vide")
    void aucuneDemande() {
        assertThat(service.execute(CLIENT)).isEmpty();
    }

    static Demande demande(UUID client, UUID prestataire, String titre) {
        return Demande.builder()
            .id(UUID.randomUUID())
            .clientId(client)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre(titre)
            .description("description")
            .adresse("Cocody")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(StatutDemande.OUVERTE)
            .build();
    }
}

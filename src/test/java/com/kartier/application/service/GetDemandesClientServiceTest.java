package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.port.in.GetDemandesClientUseCase.Query;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetDemandesClientServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID AUTRE_CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    /** Dates toutes distinctes, croissantes dans l'ordre de création des demandes de test. */
    private static final AtomicInteger MINUTES = new AtomicInteger();

    private InMemoryDemandeStore demandes;
    private GetDemandesClientService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        service = new GetDemandesClientService(demandes);
    }

    @Test
    @DisplayName("renvoie les demandes passées par le client, et seulement les siennes, la plus récente d'abord")
    void renvoieLesDemandesDuClient() {
        Demande fuite = demande(CLIENT, PRESTATAIRE, "Fuite");
        Demande prise = demande(CLIENT, null, "Prise électrique");
        demandes.existe(fuite);
        demandes.existe(prise);
        demandes.existe(demande(AUTRE_CLIENT, PRESTATAIRE, "Peinture"));

        Tranche<Demande> lues = service.execute(new Query(CLIENT, Pagination.premiere()));

        assertThat(lues.elements()).containsExactly(prise, fuite);
        assertThat(lues.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("la pagination demandée est appliquée : taille, puis page suivante après le curseur, sans doublon (#32)")
    void pagination() {
        Demande premiere = demande(CLIENT, PRESTATAIRE, "1");
        Demande deuxieme = demande(CLIENT, PRESTATAIRE, "2");
        Demande troisieme = demande(CLIENT, PRESTATAIRE, "3");
        demandes.existe(premiere);
        demandes.existe(deuxieme);
        demandes.existe(troisieme);

        Tranche<Demande> page1 = service.execute(new Query(CLIENT, new Pagination(2, null)));
        Tranche<Demande> page2 = service.execute(new Query(CLIENT, new Pagination(2, page1.suivant())));

        assertThat(page1.elements()).containsExactly(troisieme, deuxieme);
        assertThat(page1.suivant()).isEqualTo(new Curseur(deuxieme.getCreatedAt(), deuxieme.getId()));
        assertThat(page2.elements()).containsExactly(premiere);
        assertThat(page2.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("ne renvoie pas les demandes où l'utilisateur est le prestataire")
    void ignoreLesDemandesRecues() {
        demandes.existe(demande(AUTRE_CLIENT, CLIENT, "Demande reçue"));

        assertThat(service.execute(new Query(CLIENT, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("client sans demande : page vide, sans suite")
    void aucuneDemande() {
        Tranche<Demande> lues = service.execute(new Query(CLIENT, Pagination.premiere()));

        assertThat(lues.elements()).isEmpty();
        assertThat(lues.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("pagination obligatoire")
    void paginationObligatoire() {
        assertThatThrownBy(() -> new Query(CLIENT, null)).isInstanceOf(NullPointerException.class);
    }

    static Demande demande(UUID client, UUID prestataire, String titre) {
        LocalDateTime creee = LocalDateTime.of(2026, 3, 1, 9, 0).plusMinutes(MINUTES.incrementAndGet());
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
            .createdAt(creee)
            .updatedAt(creee)
            .build();
    }
}

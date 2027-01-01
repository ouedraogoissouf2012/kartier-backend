package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryDevisStore;
import com.kartier.application.port.in.GetDevisDemandeUseCase.Query;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Historique des devis d'une demande (#49), réservé à ses deux participants. */
class GetDevisDemandeServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID AUTRE_DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final LocalDateTime DEBUT = LocalDateTime.of(2026, 12, 1, 8, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryDevisStore devis;
    private GetDevisDemandeService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        devis = new InMemoryDevisStore();
        service = new GetDevisDemandeService(demandes, devis);
    }

    @ParameterizedTest(name = "participant {0}")
    @ValueSource(strings = {"client", "prestataire"})
    @DisplayName("chaque participant voit tout l'historique de la demande, le plus récent d'abord, et rien d'autre")
    void participantsVoientLHistorique(String participant) {
        demandes.existe(demande());
        Devis ancien = devis(DEMANDE, StatutDevis.REMPLACE, DEBUT);
        Devis recent = devis(DEMANDE, StatutDevis.PROPOSE, DEBUT.plusDays(2));
        devis.existe(ancien);
        devis.existe(recent);
        devis.existe(devis(AUTRE_DEMANDE, StatutDevis.PROPOSE, DEBUT.plusDays(1)));

        UUID lecteur = participant.equals("client") ? CLIENT : PRESTATAIRE;

        assertThat(service.execute(new Query(DEMANDE, lecteur, Pagination.premiere())).elements()).containsExactly(recent, ancien);
    }

    @Test
    @DisplayName("la pagination demandée est appliquée : l'historique se lit par pages, le plus récent d'abord (#32)")
    void pagination() {
        demandes.existe(demande());
        Devis premier = devis(DEMANDE, StatutDevis.REMPLACE, DEBUT);
        Devis deuxieme = devis(DEMANDE, StatutDevis.REMPLACE, DEBUT.plusDays(1));
        Devis actif = devis(DEMANDE, StatutDevis.PROPOSE, DEBUT.plusDays(2));
        devis.existe(premier);
        devis.existe(deuxieme);
        devis.existe(actif);

        Tranche<Devis> page1 = service.execute(new Query(DEMANDE, CLIENT, new Pagination(2, null)));
        Tranche<Devis> page2 = service.execute(new Query(DEMANDE, CLIENT, new Pagination(2, page1.suivant())));

        assertThat(page1.elements()).containsExactly(actif, deuxieme);
        assertThat(page2.elements()).containsExactly(premier);
        assertThat(page2.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("demande sans devis : liste vide")
    void sansDevis() {
        demandes.existe(demande());

        assertThat(service.execute(new Query(DEMANDE, CLIENT, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("un tiers et une demande introuvable reçoivent le même refus (IDOR)")
    void tiersEtIntrouvable() {
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, CLIENT, Pagination.premiere())))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Demande inaccessible");

        demandes.existe(demande());
        devis.existe(devis(DEMANDE, StatutDevis.PROPOSE, DEBUT));
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, INTRUS, Pagination.premiere())))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Demande inaccessible");
    }

    private static Devis devis(UUID demandeId, StatutDevis statut, LocalDateTime proposeLe) {
        return Devis.builder()
            .id(UUID.randomUUID())
            .demandeId(demandeId)
            .prestataireId(PRESTATAIRE)
            .montantXof(25_000)
            .description("Remplacement du siphon")
            .statut(statut)
            .proposeLe(proposeLe)
            .expireLe(proposeLe.plusDays(30))
            .clotureLe(statut == StatutDevis.PROPOSE ? null : proposeLe.plusDays(1))
            .build();
    }

    private static Demande demande() {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.EN_COURS)
            .build();
    }
}

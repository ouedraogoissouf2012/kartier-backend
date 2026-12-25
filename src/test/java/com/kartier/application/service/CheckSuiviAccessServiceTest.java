package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.port.in.CheckSuiviAccessUseCase.Query;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Autorise l'abonnement STOMP au suivi d'une demande (#11) : son client uniquement. */
class CheckSuiviAccessServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private CheckSuiviAccessService service;

    @BeforeEach
    void setUp() {
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        service = new CheckSuiviAccessService(demandes);
        demandes.existe(Demande.builder().id(DEMANDE).clientId(CLIENT).prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE).titre("Fuite sous l'évier").statut(StatutDemande.EN_COURS).build());
    }

    @Test
    @DisplayName("le client de la demande peut s'abonner")
    void clientAutorise() {
        assertThatCode(() -> service.execute(new Query(DEMANDE, CLIENT))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("le prestataire ne s'abonne pas à sa propre position")
    void prestataireRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, PRESTATAIRE)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Seul le client de la demande suit la position du prestataire");
    }

    @Test
    @DisplayName("un tiers est refusé")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, UUID.randomUUID())))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
    }

    @Test
    @DisplayName("demande inexistante : même refus qu'un tiers")
    void demandeInexistante() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesSuiviRefuseException.class)
            .hasMessage("Demande inaccessible");
    }
}

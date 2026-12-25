package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Sequestres;
import com.kartier.application.port.in.ConsulterSequestreUseCase.Query;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.Sequestre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lecture du séquestre d'une demande par ses participants (#5) : simple lecture, sans verrou ni écriture. */
class ConsulterSequestreServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final LocalDateTime TERMINEE_LE = LocalDateTime.of(2026, 12, 20, 18, 0);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final InMemoryLitigeStore litiges = new InMemoryLitigeStore();
    private final ConsulterSequestreService service = new ConsulterSequestreService(demandes, sequestres, litiges);

    @Test
    @DisplayName("client et prestataire lisent le séquestre et la date de libération automatique prévue")
    void participants() {
        Sequestre detenu = detenu(demande());

        for (UUID participant : new UUID[] {CLIENT, PRESTATAIRE}) {
            EtatSequestre etat = service.execute(new Query(DEMANDE, participant));

            assertThat(etat.sequestre()).isSameAs(detenu);
            assertThat(etat.etatLitige()).isEqualTo(EtatFondsLitige.LIBRE);
            assertThat(etat.liberationAutomatiqueLe()).isEqualTo(TERMINEE_LE.plus(Litige.DELAI_DE_SIGNALEMENT));
        }
        assertThat(demandes.verrouillees()).isEmpty();
        assertThat(sequestres.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("un litige en cours apparaît, et aucune libération automatique n'est annoncée")
    void litigeEnCours() {
        Demande terminee = demande();
        detenu(terminee);
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), terminee, CLIENT, TERMINEE_LE.plusDays(1)));

        EtatSequestre etat = service.execute(new Query(DEMANDE, CLIENT));

        assertThat(etat.etatLitige()).isEqualTo(EtatFondsLitige.BLOQUE);
        assertThat(etat.liberationAutomatiqueLe()).isNull();
    }

    @Test
    @DisplayName("demande inconnue ou d'autrui : même refus ; participant sans séquestre : 404")
    void refus() {
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, CLIENT)))
            .isInstanceOf(AccesSequestreRefuseException.class).hasMessage("Demande inaccessible");
        demande();
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, INTRUS)))
            .isInstanceOf(AccesSequestreRefuseException.class).hasMessage("Demande inaccessible");
        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, CLIENT)))
            .isInstanceOf(SequestreIntrouvableException.class);
    }

    private Demande demande() {
        Demande terminee = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, TERMINEE_LE);
        demandes.existe(terminee);
        return terminee;
    }

    private Sequestre detenu(Demande demande) {
        Sequestre detenu = Sequestres.detenu(Sequestres.enAttente(UUID.randomUUID(), demande, UUID.randomUUID(),
            TERMINEE_LE.minusDays(3)), TERMINEE_LE.minusDays(2));
        sequestres.existe(detenu);
        return detenu;
    }
}

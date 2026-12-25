package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Sequestres;
import com.kartier.application.port.in.LibererSequestreUseCase.Command;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.sequestre.AvisSequestre;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le client libère les fonds d'une prestation terminée (#5) : sous le verrou de la demande, avec la situation de ses
 * litiges lue sous ce verrou (contrat de l'ADR 0002). Les règles détaillées sont dans {@code SequestreTest}.
 */
class LibererSequestreServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID SEQUESTRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 22, 14, 0);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final InMemoryLitigeStore litiges = new InMemoryLitigeStore();
    private final RecordingNotificationPort notifications = new RecordingNotificationPort();

    @Test
    @DisplayName("le client libère : RELEASED enregistré sous le verrou de la demande, le prestataire prévenu")
    void leClientLibere() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));

        EtatSequestre etat = service().execute(new Command(DEMANDE, CLIENT));

        Sequestre libere = etat.sequestre();
        assertThat(libere.getStatut()).isEqualTo(StatutSequestre.RELEASED);
        assertThat(libere.getMotifCloture()).isEqualTo(MotifCloture.CONFIRMATION_CLIENT);
        assertThat(libere.getClosLe()).isEqualTo(MAINTENANT);
        assertThat(etat.etatLitige()).isEqualTo(EtatFondsLitige.LIBRE);
        assertThat(etat.liberationAutomatiqueLe()).isNull();
        assertThat(sequestres.enregistrements()).containsExactly(libere);
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
        assertThat(notifications.envoyees()).isEqualTo(AvisSequestre.apresCloture(libere, terminee));
    }

    @Test
    @DisplayName("demande inconnue ou d'autrui : même refus, sans révéler l'existence d'un séquestre")
    void tiers() {
        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(AccesSequestreRefuseException.class)
            .hasMessage("Demande inaccessible");

        demande(StatutDemande.TERMINEE);
        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, INTRUS)))
            .isInstanceOf(AccesSequestreRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertRienNEstEcritNiAnnonce();
    }

    @Test
    @DisplayName("participant d'une demande sans devis accepté : aucun séquestre (404)")
    void sansSequestre() {
        demande(StatutDemande.TERMINEE);

        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(SequestreIntrouvableException.class);
        assertRienNEstEcritNiAnnonce();
    }

    @Test
    @DisplayName("le prestataire ne libère pas les fonds qui lui sont destinés")
    void prestataire() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));

        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, PRESTATAIRE)))
            .isInstanceOf(AccesSequestreRefuseException.class);
        assertRienNEstEcritNiAnnonce();
    }

    @Test
    @DisplayName("un litige ouvert, lu sous le verrou, bloque la libération")
    void litigeEnCours() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), terminee, PRESTATAIRE, MAINTENANT.minusHours(1)));

        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(ConflitSequestreException.class)
            .extracting("motif").isEqualTo(Motif.LITIGE_EN_COURS);
        assertRienNEstEcritNiAnnonce();
    }

    @Test
    @DisplayName("aucun avis si l'enregistrement échoue (libération ou régularisation simultanée)")
    void pasDAvisSiLEnregistrementEchoue() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));
        sequestres.echouerAuProchainEnregistrement(new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "concurrence"));

        assertThatThrownBy(() -> service().execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(ConflitSequestreException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    private void assertRienNEstEcritNiAnnonce() {
        assertThat(sequestres.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private LibererSequestreService service() {
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new LibererSequestreService(demandes, sequestres, sequestres, litiges, notifications, horloge);
    }

    private Demande demande(StatutDemande statut) {
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, statut, MAINTENANT.minusHours(2));
        demandes.existe(demande);
        return demande;
    }

    private static Sequestre detenu(Demande demande) {
        return Sequestres.detenu(Sequestres.enAttente(SEQUESTRE, demande, UUID.randomUUID(), MAINTENANT.minusDays(3)),
            MAINTENANT.minusDays(2));
    }
}

package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Sequestres;
import com.kartier.application.port.in.EnregistrerEncaissementUseCase.Command;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.AvisSequestre;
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
 * Encaissement confirmé par le prestataire de paiement (#5, appelé par #4) : la demande est verrouillée avant de relire
 * le séquestre, la transition est enregistrée sous condition, les parties sont prévenues. Les règles détaillées sont
 * dans {@code SequestreTest}.
 */
class EnregistrerEncaissementServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID SEQUESTRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 22, 14, 0);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final RecordingNotificationPort notifications = new RecordingNotificationPort();

    @Test
    @DisplayName("PENDING → HELD sous le verrou de la demande ; client et prestataire prévenus")
    void encaissement() {
        Demande demande = demande(StatutDemande.EN_COURS);
        sequestres.existe(enAttente(demande));

        Sequestre detenu = service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT));

        assertThat(detenu.getStatut()).isEqualTo(StatutSequestre.HELD);
        assertThat(detenu.getEncaisseLe()).isEqualTo(MAINTENANT);
        assertThat(sequestres.enregistrements()).containsExactly(detenu);
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
        assertThat(notifications.envoyees()).isEqualTo(AvisSequestre.apresEncaissement(detenu, demande));
    }

    @Test
    @DisplayName("confirmation rejouée : renvoie le séquestre tel quel, sans écriture ni nouvel avis")
    void rejouee() {
        demande(StatutDemande.EN_COURS);
        Sequestre detenu = Sequestres.detenu(enAttente(demandes.findById(DEMANDE).orElseThrow()), MAINTENANT.minusHours(1));
        sequestres.existe(detenu);

        Sequestre renvoye = service().execute(new Command(SEQUESTRE, Sequestres.REFERENCE_ENCAISSEMENT, Sequestres.MONTANT));

        assertThat(renvoye).isSameAs(detenu);
        assertThat(sequestres.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("paiement arrivé après l'annulation : enregistré et à rembourser, avis de remboursement")
    void apresAnnulation() {
        Demande annulee = demande(StatutDemande.ANNULEE);
        sequestres.existe(Sequestres.annule(enAttente(annulee), MAINTENANT.minusHours(1)));

        Sequestre rembourse = service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT));

        assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
        assertThat(rembourse.getRepartition()).contains(new Repartition(0, Sequestres.MONTANT));
        assertThat(notifications.envoyees()).isEqualTo(AvisSequestre.apresCloture(rembourse, annulee));
    }

    @Test
    @DisplayName("montant non conforme ou second paiement : refus, rien d'écrit ni d'annoncé")
    void refus() {
        Demande demande = demande(StatutDemande.EN_COURS);
        sequestres.existe(enAttente(demande));

        assertThatThrownBy(() -> service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT - 1)))
            .isInstanceOf(ConflitSequestreException.class)
            .extracting("motif").isEqualTo(Motif.MONTANT_NON_CONFORME);
        sequestres.modifieEnBase(Sequestres.detenu(enAttente(demande), MAINTENANT.minusHours(1)));
        assertThatThrownBy(() -> service().execute(new Command(SEQUESTRE, "FLW-AUTRE", Sequestres.MONTANT)))
            .isInstanceOf(ConflitSequestreException.class)
            .extracting("motif").isEqualTo(Motif.ENCAISSEMENT_EN_DOUBLE);
        assertThat(sequestres.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("aucun avis si l'enregistrement échoue (modification concurrente)")
    void pasDAvisSiLEnregistrementEchoue() {
        sequestres.existe(enAttente(demande(StatutDemande.EN_COURS)));
        sequestres.echouerAuProchainEnregistrement(new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "concurrence"));

        assertThatThrownBy(() -> service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT)))
            .isInstanceOf(ConflitSequestreException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("séquestre inconnu : introuvable, aucune demande verrouillée ; séquestre sans demande : incohérence franche")
    void introuvable() {
        assertThatThrownBy(() -> service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT)))
            .isInstanceOf(SequestreIntrouvableException.class);
        assertThat(demandes.verrouillees()).isEmpty();

        sequestres.existe(enAttente(Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, MAINTENANT)));
        assertThatThrownBy(() -> service().execute(new Command(SEQUESTRE, "FLW-42", Sequestres.MONTANT)))
            .isInstanceOf(IllegalStateException.class);
    }

    private EnregistrerEncaissementService service() {
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new EnregistrerEncaissementService(sequestres, sequestres, demandes, notifications, horloge);
    }

    private Demande demande(StatutDemande statut) {
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, statut, MAINTENANT.minusDays(1));
        demandes.existe(demande);
        return demande;
    }

    private static Sequestre enAttente(Demande demande) {
        return Sequestres.enAttente(SEQUESTRE, demande, UUID.randomUUID(), MAINTENANT.minusDays(2));
    }
}

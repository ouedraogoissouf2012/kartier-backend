package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingReglementSequestre;
import com.kartier.application.fake.Sequestres;
import com.kartier.application.port.in.TransmettreReglementUseCase.Issue;
import com.kartier.application.port.in.TransmettreReglementUseCase.Resultat;
import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutReglement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Transmission d'un ordre de règlement au prestataire de paiement (#5, port implémenté par #4) : rien n'est noté
 * transmis tant que le prestataire de paiement ne l'a pas accepté.
 */
class TransmettreReglementServiceTest {

    private static final UUID SEQUESTRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 3, 5);
    private static final Demande DEMANDE = Litiges.demande(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
        StatutDemande.TERMINEE, MAINTENANT.minusDays(8));

    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final RecordingReglementSequestre prestataireDePaiement = new RecordingReglementSequestre();

    @Test
    @DisplayName("ordre accepté : transmis sous sa référence, à l'heure de l'horloge")
    void transmis() {
        Sequestre regle = regle();
        sequestres.existe(regle);
        prestataireDePaiement.repondre(new ReglementSequestrePort.Transmis("FLW-TRF-7"));

        Resultat resultat = service().execute(SEQUESTRE);

        assertThat(resultat).isEqualTo(new Resultat(Issue.TRANSMIS, "FLW-TRF-7"));
        assertThat(prestataireDePaiement.ordres()).containsExactly(regle.ordreDeReglement());
        assertThat(sequestres.enregistrements()).singleElement().satisfies(transmis -> {
            assertThat(transmis.getReglement()).isEqualTo(StatutReglement.TRANSMIS);
            assertThat(transmis.getReferenceReglement()).isEqualTo("FLW-TRF-7");
            assertThat(transmis.getReglementTransmisLe()).isEqualTo(MAINTENANT);
        });
    }

    @Test
    @DisplayName("prestataire de paiement indisponible ou non configuré : rien n'est noté, l'ordre reste à transmettre")
    void indisponible() {
        sequestres.existe(regle());
        prestataireDePaiement.repondre(new ReglementSequestrePort.Indisponible("aucun prestataire de paiement configuré"));

        Resultat resultat = service().execute(SEQUESTRE);

        assertThat(resultat).isEqualTo(new Resultat(Issue.INDISPONIBLE, "aucun prestataire de paiement configuré"));
        assertThat(sequestres.enregistrements()).isEmpty();
        assertThat(sequestres.findById(SEQUESTRE)).get().extracting(Sequestre::getReglement).isEqualTo(StatutReglement.A_TRANSMETTRE);
    }

    @Test
    @DisplayName("ordre déjà transmis : rien n'est retransmis")
    void dejaTransmis() {
        sequestres.existe(Sequestres.transmis(regle(), MAINTENANT.minusMinutes(5)));

        assertThat(service().execute(SEQUESTRE)).isEqualTo(new Resultat(Issue.DEJA_TRANSMIS, Sequestres.REFERENCE_REGLEMENT));
        assertThat(prestataireDePaiement.ordres()).isEmpty();
    }

    @Test
    @DisplayName("une autre instance a noté la transmission entre-temps : conflit, sans écrasement")
    void concurrence() {
        sequestres.existe(regle());
        prestataireDePaiement.repondre(new ReglementSequestrePort.Transmis("FLW-TRF-7"));
        sequestres.echouerAuProchainEnregistrement(new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "concurrence"));

        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(ConflitSequestreException.class);
    }

    @Test
    @DisplayName("séquestre inconnu, ou sans ordre de règlement (fonds non réglés) : erreur franche, rien n'est transmis")
    void sansOrdre() {
        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(SequestreIntrouvableException.class);

        sequestres.existe(detenu());
        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(IllegalStateException.class);
        assertThat(prestataireDePaiement.ordres()).isEmpty();
    }

    private TransmettreReglementService service() {
        return new TransmettreReglementService(sequestres, sequestres, prestataireDePaiement, new HorlogeDeTest(MAINTENANT));
    }

    private static Sequestre detenu() {
        return Sequestres.detenu(Sequestres.enAttente(SEQUESTRE, DEMANDE, UUID.randomUUID(), MAINTENANT.minusDays(12)),
            MAINTENANT.minusDays(11));
    }

    private static Sequestre regle() {
        return Sequestres.regle(detenu(), new Repartition(Sequestres.MONTANT, 0), MotifCloture.LIBERATION_AUTOMATIQUE, null,
            MAINTENANT.minusMinutes(10));
    }
}

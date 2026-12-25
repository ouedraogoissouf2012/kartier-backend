package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Sequestres;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.AvisSequestre;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Régularisation d'un séquestre par la tâche planifiée (#5) : la demande est verrouillée avant de relire le séquestre et
 * ses litiges (contrat de l'ADR 0002), puis la décision du domaine est enregistrée sous condition et annoncée. Les cas
 * détaillés sont dans {@code SequestreTest}.
 */
class RegulariserSequestreServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID SEQUESTRE = UUID.randomUUID();
    private static final LocalDateTime TERMINEE_LE = LocalDateTime.of(2026, 12, 10, 18, 0);
    private static final LocalDateTime FIN_DU_DELAI = TERMINEE_LE.plus(Litige.DELAI_DE_SIGNALEMENT);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final InMemoryLitigeStore litiges = new InMemoryLitigeStore();
    private final RecordingNotificationPort notifications = new RecordingNotificationPort();
    private final HorlogeDeTest horloge = new HorlogeDeTest(FIN_DU_DELAI);

    @Test
    @DisplayName("délai de signalement écoulé sans litige : libération automatique, enregistrée sous le verrou et annoncée")
    void liberationAutomatique() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));

        Sequestre libere = service().execute(SEQUESTRE).orElseThrow();

        assertThat(libere.getStatut()).isEqualTo(StatutSequestre.RELEASED);
        assertThat(libere.getMotifCloture()).isEqualTo(MotifCloture.LIBERATION_AUTOMATIQUE);
        assertThat(libere.getClosLe()).isEqualTo(FIN_DU_DELAI);
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
        assertThat(sequestres.enregistrements()).containsExactly(libere);
        assertThat(notifications.envoyees()).isEqualTo(AvisSequestre.apresCloture(libere, terminee));
    }

    @Test
    @DisplayName("idempotente : un second passage ne fait plus rien")
    void idempotente() {
        sequestres.existe(detenu(demande(StatutDemande.TERMINEE)));

        service().execute(SEQUESTRE);
        Optional<Sequestre> second = service().execute(SEQUESTRE);

        assertThat(second).isEmpty();
        assertThat(sequestres.enregistrements()).hasSize(1);
        assertThat(notifications.envoyees()).hasSize(2);
    }

    @Test
    @DisplayName("un litige en cours, lu sous le verrou, bloque la libération : rien d'écrit ni d'annoncé")
    void litigeEnCours() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), terminee, CLIENT, TERMINEE_LE.plusDays(6)));

        assertThat(service().execute(SEQUESTRE)).isEmpty();
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
        assertThat(sequestres.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("un litige tranché impose sa répartition")
    void decision() {
        Demande terminee = demande(StatutDemande.TERMINEE);
        sequestres.existe(detenu(terminee));
        Litige ouvert = Litiges.ouvert(UUID.randomUUID(), terminee, CLIENT, TERMINEE_LE.plusDays(1));
        litiges.existe(Litiges.tranche(Litiges.enMediation(ouvert, TERMINEE_LE.plusDays(2)), BeneficiaireDecision.PARTAGE, 40,
            ADMIN, TERMINEE_LE.plusDays(3)));
        horloge.regler(TERMINEE_LE.plusDays(3).plusMinutes(5));

        Sequestre reparti = service().execute(SEQUESTRE).orElseThrow();

        assertThat(reparti.getStatut()).isEqualTo(StatutSequestre.SPLIT);
        assertThat(reparti.getRepartition()).contains(new Repartition(10_000, 15_000));
        assertThat(reparti.getLitigeId()).isEqualTo(ouvert.getId());
    }

    @Test
    @DisplayName("rien à faire avant la fin du délai : aucune écriture")
    void avantLeDelai() {
        sequestres.existe(detenu(demande(StatutDemande.TERMINEE)));
        horloge.regler(FIN_DU_DELAI.minusSeconds(1));

        assertThat(service().execute(SEQUESTRE)).isEmpty();
        assertThat(sequestres.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("aucun avis si l'enregistrement échoue (une autre instance est passée avant)")
    void concurrence() {
        sequestres.existe(detenu(demande(StatutDemande.TERMINEE)));
        sequestres.echouerAuProchainEnregistrement(new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "concurrence"));

        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(ConflitSequestreException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("séquestre inconnu : introuvable ; séquestre sans demande : incohérence franche")
    void incoherences() {
        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(SequestreIntrouvableException.class);

        sequestres.existe(detenu(Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, TERMINEE_LE)));
        assertThatThrownBy(() -> service().execute(SEQUESTRE)).isInstanceOf(IllegalStateException.class);
    }

    private RegulariserSequestreService service() {
        return new RegulariserSequestreService(sequestres, sequestres, demandes, litiges, notifications, horloge);
    }

    private Demande demande(StatutDemande statut) {
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, statut, TERMINEE_LE);
        demandes.existe(demande);
        return demande;
    }

    private static Sequestre detenu(Demande demande) {
        return Sequestres.detenu(Sequestres.enAttente(SEQUESTRE, demande, UUID.randomUUID(), TERMINEE_LE.minusDays(3)),
            TERMINEE_LE.minusDays(2));
    }
}

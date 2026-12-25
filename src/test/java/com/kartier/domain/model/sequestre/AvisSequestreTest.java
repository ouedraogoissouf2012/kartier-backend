package com.kartier.domain.model.sequestre;

import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Sequestres;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Repartition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Avis aux parties d'un séquestre (#5) : chacune apprend ce que le mouvement change pour elle, au futur tant que le
 * prestataire de paiement n'a rien exécuté (« Kartier vous versera »), et jamais rien quand aucun fonds n'existe.
 */
class AvisSequestreTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 30);
    private static final Demande DEMANDE = Litiges.demande(UUID.randomUUID(), CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, T);
    private static final Sequestre EN_ATTENTE = Sequestres.enAttente(UUID.randomUUID(), DEMANDE, UUID.randomUUID(), T);
    private static final Sequestre DETENU = Sequestres.detenu(EN_ATTENTE, T.plusHours(1));

    @Test
    @DisplayName("paiement reçu : le client sait son argent conservé, le prestataire sait qu'il sera payé après la prestation")
    void encaissement() {
        assertThat(AvisSequestre.apresEncaissement(DETENU, DEMANDE)).containsExactly(
            new Notification(CLIENT, "Paiement reçu", "Votre paiement de 25 000 FCFA pour « Chauffe-eau qui fuit » est "
                + "reçu. Kartier le conserve jusqu'à la fin de la prestation."),
            new Notification(PRESTATAIRE, "Paiement sécurisé", "Le client a payé 25 000 FCFA pour « Chauffe-eau qui fuit ». "
                + "Kartier vous les versera une fois la prestation terminée."));
        assertThatThrownBy(() -> AvisSequestre.apresEncaissement(EN_ATTENTE, DEMANDE)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("confirmation du client : seul le prestataire est prévenu, le client vient d'agir lui-même")
    void confirmationClient() {
        Sequestre libere = regle(new Repartition(25_000, 0), MotifCloture.CONFIRMATION_CLIENT);

        assertThat(AvisSequestre.apresCloture(libere, DEMANDE)).containsExactly(
            new Notification(PRESTATAIRE, "Fonds libérés", "Kartier vous versera 25 000 FCFA pour la demande « Chauffe-eau "
                + "qui fuit » : le client a confirmé la prestation."));
    }

    @Test
    @DisplayName("libération automatique : le prestataire sera payé, le client apprend la fin de la protection")
    void liberationAutomatique() {
        Sequestre libere = regle(new Repartition(25_000, 0), MotifCloture.LIBERATION_AUTOMATIQUE);

        assertThat(AvisSequestre.apresCloture(libere, DEMANDE)).containsExactly(
            new Notification(CLIENT, "Paiement libéré", "Les 25 000 FCFA de la demande « Chauffe-eau qui fuit » sont "
                + "libérés au prestataire : le délai de signalement est écoulé sans litige."),
            new Notification(PRESTATAIRE, "Fonds libérés", "Kartier vous versera 25 000 FCFA pour la demande « Chauffe-eau "
                + "qui fuit » : le délai de signalement est écoulé sans litige."));
    }

    @Test
    @DisplayName("remboursement (demande annulée) : le client sera remboursé, le prestataire sait que les fonds sont rendus")
    void remboursement() {
        Sequestre rembourse = regle(new Repartition(0, 25_000), MotifCloture.DEMANDE_ANNULEE);

        assertThat(AvisSequestre.apresCloture(rembourse, DEMANDE)).containsExactly(
            new Notification(CLIENT, "Remboursement", "Kartier vous remboursera 25 000 FCFA pour la demande « Chauffe-eau "
                + "qui fuit » : la demande a été annulée."),
            new Notification(PRESTATAIRE, "Fonds rendus au client", "Les 25 000 FCFA de la demande « Chauffe-eau qui fuit » "
                + "sont remboursés au client : la demande a été annulée."));
    }

    @Test
    @DisplayName("décision partagée : chacun apprend sa part")
    void partage() {
        Sequestre reparti = regle(new Repartition(10_000, 15_000), MotifCloture.DECISION_LITIGE);

        assertThat(AvisSequestre.apresCloture(reparti, DEMANDE)).containsExactly(
            new Notification(CLIENT, "Remboursement", "Kartier vous remboursera 15 000 FCFA pour la demande « Chauffe-eau "
                + "qui fuit » : décision du litige."),
            new Notification(PRESTATAIRE, "Fonds libérés", "Kartier vous versera 10 000 FCFA pour la demande « Chauffe-eau "
                + "qui fuit » : décision du litige."));
    }

    @Test
    @DisplayName("annulation avant tout paiement : aucun fonds, aucun avis ; un séquestre non clos n'a pas d'avis de clôture")
    void sansFonds() {
        assertThat(AvisSequestre.apresCloture(Sequestres.annule(EN_ATTENTE, T), DEMANDE)).isEmpty();
        assertThatThrownBy(() -> AvisSequestre.apresCloture(DETENU, DEMANDE)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Sequestre regle(Repartition repartition, MotifCloture motif) {
        return Sequestres.regle(DETENU, repartition, motif, null, T.plusDays(8));
    }
}

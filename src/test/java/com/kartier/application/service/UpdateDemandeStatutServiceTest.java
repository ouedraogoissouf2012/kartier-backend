package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryPositionSuiviStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase.Command;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Changement de statut d'une demande (#21) : seul un participant agit, selon la machine d'états du
 * domaine, et c'est l'autre partie qui est notifiée. Les règles détaillées sont dans {@code StatutDemandeTest}
 * et {@code DemandeTest} ; ici, l'orchestration (enregistrement, notification, refus sans effet de bord).
 */
class UpdateDemandeStatutServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();

    private InMemoryDemandeStore demandes;
    private RecordingNotificationPort notifications;
    private InMemoryPositionSuiviStore positions;
    private UpdateDemandeStatutService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        notifications = new RecordingNotificationPort();
        positions = new InMemoryPositionSuiviStore();
        service = new UpdateDemandeStatutService(demandes, demandes, notifications, positions);
    }

    @ParameterizedTest(name = "prestataire : {0} → {1} ⇒ « {2} » au client")
    @CsvSource({
        "OUVERTE,  EN_COURS, Demande acceptée",
        "OUVERTE,  ANNULEE,  Demande refusée",
        "EN_COURS, TERMINEE, Demande terminée",
    })
    @DisplayName("quand le prestataire agit, le client reçoit une notification selon le nouveau statut")
    void prestataireNotifieLeClient(StatutDemande depart, StatutDemande cible, String titre) {
        demandes.existe(demande(depart, CLIENT, PRESTATAIRE));

        Demande modifiee = service.execute(new Command(DEMANDE, PRESTATAIRE, cible));

        assertThat(modifiee.getStatut()).isEqualTo(cible);
        assertThat(demandes.sauvegardes()).singleElement().extracting(Demande::getStatut).isEqualTo(cible);
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(CLIENT, titre, titre + " : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("quand le client annule, c'est le prestataire qui est notifié (et non le client lui-même)")
    void clientAnnuleEtNotifieLePrestataire() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));

        Demande modifiee = service.execute(new Command(DEMANDE, CLIENT, StatutDemande.ANNULEE));

        assertThat(modifiee.getStatut()).isEqualTo(StatutDemande.ANNULEE);
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(PRESTATAIRE, "Demande annulée", "Demande annulée par le client : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("le client annule une demande sans prestataire : enregistrée, personne à notifier")
    void clientAnnuleSansPrestataire() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, null));

        service.execute(new Command(DEMANDE, CLIENT, StatutDemande.ANNULEE));

        assertThat(demandes.sauvegardes()).singleElement().extracting(Demande::getStatut).isEqualTo(StatutDemande.ANNULEE);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("un utilisateur étranger à la demande est refusé : rien n'est enregistré ni notifié (IDOR)")
    void tiersRefuse() {
        demandes.existe(demande(StatutDemande.EN_COURS, CLIENT, PRESTATAIRE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, INTRUS, StatutDemande.TERMINEE)))
            .isInstanceOf(AccesDemandeRefuseException.class);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
        assertThat(demandes.findById(DEMANDE)).get().extracting(Demande::getStatut).isEqualTo(StatutDemande.EN_COURS);
    }

    @Test
    @DisplayName("le client ne peut pas accepter sa propre demande : rien n'est enregistré ni notifié")
    void clientNePeutPasAccepter() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT, StatutDemande.EN_COURS)))
            .isInstanceOf(AccesDemandeRefuseException.class);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("transition inexistante (une demande terminée ne se rouvre pas) : rien n'est enregistré ni notifié")
    void transitionInexistante() {
        demandes.existe(demande(StatutDemande.TERMINEE, CLIENT, PRESTATAIRE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.OUVERTE)))
            .isInstanceOf(TransitionStatutInvalideException.class);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("seul le statut change, toutes les autres données sont conservées (dont la date de mise à jour)")
    void conserveLesDonneesDeLaDemande() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));

        Demande modifiee = service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS));

        assertThat(modifiee)
            .usingRecursiveComparison()
            .ignoringFields("statut")
            .isEqualTo(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));
    }

    @Test
    @DisplayName("aucune notification quand la demande n'a pas de client")
    void pasDeNotificationSansClient() {
        demandes.existe(demande(StatutDemande.OUVERTE, null, PRESTATAIRE));

        service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS));

        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("demande inconnue : le même refus (403) qu'une demande d'autrui, rien n'est enregistré ni notifié (#28)")
    void demandeIntrouvable() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));

        Throwable inconnue = catchThrowable(() -> service.execute(new Command(UUID.randomUUID(), PRESTATAIRE, StatutDemande.EN_COURS)));
        Throwable dAutrui = catchThrowable(() -> service.execute(new Command(DEMANDE, INTRUS, StatutDemande.EN_COURS)));

        // Anti-énumération (#22, ADR 0007) : un tiers ne distingue pas une demande inexistante d'une demande d'autrui.
        assertThat(inconnue).isExactlyInstanceOf(AccesDemandeRefuseException.class).hasMessage("Demande inaccessible");
        assertThat(dAutrui).isExactlyInstanceOf(AccesDemandeRefuseException.class).hasMessage("Demande inaccessible");
        assertThat(((RefusMetierException) inconnue).getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        assertThat(((RefusMetierException) dAutrui).getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
        assertThat(positions.effacements()).isEmpty();
    }

    @Test
    @DisplayName("aucune notification quand l'enregistrement du nouveau statut échoue")
    void pasDeNotificationSiLEnregistrementEchoue() {
        demandes.existe(demande(StatutDemande.EN_COURS, CLIENT, PRESTATAIRE));
        demandes.echouerAuProchainSave(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.TERMINEE)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @ParameterizedTest(name = "{0} → {1} par {2}")
    @CsvSource({
        "EN_COURS, TERMINEE, PRESTATAIRE",
        "OUVERTE,  ANNULEE,  PRESTATAIRE",
        "OUVERTE,  ANNULEE,  CLIENT",
    })
    @DisplayName("fin du suivi (#11) : la position du prestataire est effacée dès que la demande quitte l'intervention")
    void finDuSuiviEffaceLaPosition(StatutDemande depart, StatutDemande cible, String acteur) {
        demandes.existe(demande(depart, CLIENT, PRESTATAIRE));
        positions.existe(positionRecente());

        service.execute(new Command(DEMANDE, "CLIENT".equals(acteur) ? CLIENT : PRESTATAIRE, cible));

        assertThat(positions.effacements()).containsExactly(DEMANDE);
        assertThat(positions.findByDemandeId(DEMANDE)).isEmpty();
    }

    @Test
    @DisplayName("la demande est chargée en la verrouillant : une publication de position concurrente attend la clôture (#11)")
    void demandeVerrouillee() {
        demandes.existe(demande(StatutDemande.EN_COURS, CLIENT, PRESTATAIRE));

        service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.TERMINEE));

        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
    }

    @Test
    @DisplayName("acceptation (OUVERTE → EN_COURS) : le suivi commence, rien n'est effacé")
    void acceptationNEffaceRien() {
        demandes.existe(demande(StatutDemande.OUVERTE, CLIENT, PRESTATAIRE));
        positions.existe(positionRecente());

        service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS));

        assertThat(positions.effacements()).isEmpty();
        assertThat(positions.findByDemandeId(DEMANDE)).isPresent();
    }

    @Test
    @DisplayName("changement de statut refusé ou en échec : la position n'est pas effacée")
    void refusNEffaceRien() {
        demandes.existe(demande(StatutDemande.EN_COURS, CLIENT, PRESTATAIRE));
        positions.existe(positionRecente());

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, INTRUS, StatutDemande.TERMINEE)))
            .isInstanceOf(AccesDemandeRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT, StatutDemande.TERMINEE)))
            .isInstanceOf(AccesDemandeRefuseException.class);
        demandes.echouerAuProchainSave(new IllegalStateException("base indisponible"));
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.TERMINEE)))
            .isInstanceOf(IllegalStateException.class);

        assertThat(positions.effacements()).isEmpty();
        assertThat(positions.findByDemandeId(DEMANDE)).isPresent();
    }

    private static PositionSuivi positionRecente() {
        return new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), LocalDateTime.of(2026, 3, 2, 11, 30));
    }

    private static Demande demande(StatutDemande statut, UUID clientId, UUID prestataireId) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(clientId)
            .clientNom("Awa Koné")
            .prestataireId(prestataireId)
            .prestataireNom("Yao Kouassi")
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .adresse("Cocody, Abidjan")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(statut)
            .createdAt(LocalDateTime.of(2026, 3, 1, 10, 0))
            .updatedAt(LocalDateTime.of(2026, 3, 2, 11, 0))
            .build();
    }
}

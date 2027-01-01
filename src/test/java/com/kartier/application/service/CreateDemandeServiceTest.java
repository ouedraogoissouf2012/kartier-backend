package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.CreateDemandeUseCase.Command;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Création d'une demande (#24) : seul un client actif en base crée une demande, et le prestataire visé, s'il y en a un,
 * est un prestataire actif en base. Un refus n'écrit rien et ne notifie personne.
 */
class CreateDemandeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID AUTRE_CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000002");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    private static final UUID AUTRE_PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID PRESTATAIRE_DESACTIVE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID INCONNU = UUID.fromString("99999999-0000-0000-0000-000000000001");

    /** Comptes qu'une demande ne peut pas viser, désignés par un nom lisible dans le rapport des tests paramétrés. */
    private static final Map<String, UUID> NON_PRESTATAIRES = Map.of(
        "inexistant", INCONNU,
        "autre client", AUTRE_CLIENT,
        "le client lui-même", CLIENT,
        "administrateur", ADMIN,
        "prestataire désactivé", PRESTATAIRE_DESACTIVE);

    private InMemoryUserStore users;
    private InMemoryDemandeStore demandes;
    private RecordingNotificationPort notifications;
    private CreateDemandeService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        demandes = new InMemoryDemandeStore();
        notifications = new RecordingNotificationPort();
        service = new CreateDemandeService(users, demandes, notifications);
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.client(AUTRE_CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.prestataire(AUTRE_PRESTATAIRE));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE_DESACTIVE).toBuilder().actif(false).build());
        users.existe(Utilisateurs.admin(ADMIN));
    }

    @Test
    @DisplayName("la demande est enregistrée au statut OUVERTE avec les données de la commande")
    void enregistreLaDemandeOuverte() {
        Demande creee = service.execute(commande(CLIENT, PRESTATAIRE));

        assertThat(creee.getId()).isNotNull();
        assertThat(demandes.sauvegardes()).singleElement().satisfies(d -> {
            assertThat(d.getClientId()).isEqualTo(CLIENT);
            assertThat(d.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(d.getCategorie()).isEqualTo(CategorieService.PLOMBERIE);
            assertThat(d.getTitre()).isEqualTo("Fuite sous l'évier");
            assertThat(d.getDescription()).isEqualTo("L'eau coule depuis ce matin");
            assertThat(d.getAdresse()).isEqualTo("Cocody, Abidjan");
            assertThat(d.getLatitude()).isEqualTo(5.35);
            assertThat(d.getLongitude()).isEqualTo(-3.98);
            assertThat(d.getStatut()).isEqualTo(StatutDemande.OUVERTE);
        });
    }

    @Test
    @DisplayName("la demande porte les noms du client et du prestataire, ceux des comptes relus pour les contrôles (#31)")
    void nomsDesParticipants() {
        users.existe(Utilisateurs.client(CLIENT).toBuilder().nom("Awa Kouassi").build());
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().nom("Yao Plombier").build());

        Demande creee = service.execute(commande(CLIENT, PRESTATAIRE));

        assertThat(creee.getClientNom()).isEqualTo("Awa Kouassi");
        assertThat(creee.getPrestataireNom()).isEqualTo("Yao Plombier");
        assertThat(demandes.sauvegardes()).singleElement().satisfies(d -> {
            assertThat(d.getClientNom()).as("le port ne relit aucun compte : il reçoit les noms").isEqualTo("Awa Kouassi");
            assertThat(d.getPrestataireNom()).isEqualTo("Yao Plombier");
        });
    }

    @Test
    @DisplayName("sans prestataire visé : le nom du client, aucun nom de prestataire")
    void nomSansPrestataire() {
        users.existe(Utilisateurs.client(CLIENT).toBuilder().nom("Awa Kouassi").build());

        Demande creee = service.execute(commande(CLIENT, null));

        assertThat(creee.getClientNom()).isEqualTo("Awa Kouassi");
        assertThat(creee.getPrestataireNom()).isNull();
    }

    @Test
    @DisplayName("le prestataire visé reçoit une notification « Nouvelle demande »")
    void notifieLePrestataire() {
        service.execute(commande(CLIENT, PRESTATAIRE));

        assertThat(notifications.envoyees()).containsExactly(new Notification(
            PRESTATAIRE,
            "Nouvelle demande",
            "Vous avez reçu une nouvelle demande : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("sans prestataire visé : la demande est enregistrée, sans notification")
    void sansPrestataire() {
        service.execute(commande(CLIENT, null));

        assertThat(demandes.sauvegardes()).singleElement()
            .satisfies(d -> assertThat(d.getPrestataireId()).isNull());
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("aucune notification quand l'enregistrement de la demande échoue")
    void pasDeNotificationSiLEnregistrementEchoue() {
        demandes.echouerAuProchainSave(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.execute(commande(CLIENT, PRESTATAIRE)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("un prestataire ne crée pas de demande, ni pour un autre prestataire ni pour lui-même : refusé (403)")
    void prestataireRefuse() {
        assertRefuse(commande(PRESTATAIRE, AUTRE_PRESTATAIRE), "Seul un client peut créer une demande");
        assertRefuse(commande(PRESTATAIRE, PRESTATAIRE), "Seul un client peut créer une demande");
        assertRefuse(commande(PRESTATAIRE, null), "Seul un client peut créer une demande");
    }

    @Test
    @DisplayName("un administrateur ne crée pas de demande : refusé (403)")
    void adminRefuse() {
        assertRefuse(commande(ADMIN, PRESTATAIRE), "Seul un client peut créer une demande");
    }

    @Test
    @DisplayName("compte absent de la base (jeton d'un compte disparu) : même refus qu'un prestataire")
    void compteInconnuRefuse() {
        assertRefuse(commande(INCONNU, PRESTATAIRE), "Seul un client peut créer une demande");
    }

    @Test
    @DisplayName("client désactivé en base, jeton encore valide : refusé (403)")
    void clientDesactiveRefuse() {
        users.existe(Utilisateurs.client(CLIENT).toBuilder().actif(false).build());

        assertRefuse(commande(CLIENT, PRESTATAIRE), "Compte désactivé");
        assertRefuse(commande(CLIENT, null), "Compte désactivé");
    }

    @Test
    @DisplayName("prestataire désactivé : refusé pour son rôle, sans apprendre que son compte est désactivé")
    void prestataireDesactiveRefusePourSonRole() {
        assertRefuse(commande(PRESTATAIRE_DESACTIVE, PRESTATAIRE), "Seul un client peut créer une demande");
    }

    @ParameterizedTest(name = "prestataire visé : {0}")
    @ValueSource(strings = {"inexistant", "autre client", "le client lui-même", "administrateur", "prestataire désactivé"})
    @DisplayName("prestataire visé qui n'est pas un prestataire actif : refusé (403), avec le même message dans tous les cas")
    void prestataireViseRefuse(String compte) {
        assertRefuse(commande(CLIENT, NON_PRESTATAIRES.get(compte)), "Prestataire inaccessible");
    }

    @Test
    @DisplayName("l'appelant est contrôlé avant le prestataire visé : un refusé n'apprend rien du compte qu'il vise")
    void appelantAvantPrestataireVise() {
        assertRefuse(commande(PRESTATAIRE, INCONNU), "Seul un client peut créer une demande");
        assertRefuse(commande(ADMIN, AUTRE_CLIENT), "Seul un client peut créer une demande");

        users.existe(Utilisateurs.client(CLIENT).toBuilder().actif(false).build());
        assertRefuse(commande(CLIENT, PRESTATAIRE_DESACTIVE), "Compte désactivé");
    }

    @Test
    @DisplayName("sans coordonnées : la demande est enregistrée sans position (#33)")
    void sansCoordonnees() {
        service.execute(commande(CLIENT, PRESTATAIRE, null, null));

        assertThat(demandes.sauvegardes()).singleElement().satisfies(d -> {
            assertThat(d.getLatitude()).isNull();
            assertThat(d.getLongitude()).isNull();
        });
    }

    @Test
    @DisplayName("coordonnées aux bornes (pôles, antiméridien) : enregistrées telles quelles (#33)")
    void coordonneesAuxBornes() {
        service.execute(commande(CLIENT, null, -90.0, 180.0));

        assertThat(demandes.sauvegardes()).singleElement().satisfies(d -> {
            assertThat(d.getLatitude()).isEqualTo(-90.0);
            assertThat(d.getLongitude()).isEqualTo(180.0);
        });
    }

    @ParameterizedTest(name = "({0}, {1})")
    @CsvSource(nullValues = "absente", value = {
        "5.35, absente", "absente, -3.98", "90.000001, -3.98", "-91, -3.98", "5.35, 180.000001", "5.35, -181",
        "NaN, -3.98", "5.35, NaN", "Infinity, -3.98", "5.35, -Infinity",
    })
    @DisplayName("coordonnée seule, hors bornes ou non finie : refusée (400), rien n'est enregistré ni notifié (#33)")
    void coordonneesInvalides(Double latitude, Double longitude) {
        assertThatThrownBy(() -> service.execute(commande(CLIENT, PRESTATAIRE, latitude, longitude)))
            .isInstanceOf(CoordonneesInvalidesException.class);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("l'accès est contrôlé avant la saisie : un compte refusé n'apprend rien de la validité de ses coordonnées (#33)")
    void accesAvantCoordonnees() {
        assertRefuse(commande(PRESTATAIRE, null, 91.0, 0.0), "Seul un client peut créer une demande");
        assertRefuse(commande(CLIENT, INCONNU, 91.0, 0.0), "Prestataire inaccessible");
    }

    private void assertRefuse(Command commande, String message) {
        assertThatThrownBy(() -> service.execute(commande))
            .isInstanceOf(AccesDemandeRefuseException.class)
            .hasMessage(message);
        assertThat(demandes.sauvegardes()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static Command commande(UUID clientId, UUID prestataireId) {
        return commande(clientId, prestataireId, 5.35, -3.98);
    }

    private static Command commande(UUID clientId, UUID prestataireId, Double latitude, Double longitude) {
        return new Command(
            clientId,
            prestataireId,
            CategorieService.PLOMBERIE,
            "Fuite sous l'évier",
            "L'eau coule depuis ce matin",
            "Cocody, Abidjan",
            latitude,
            longitude);
    }
}

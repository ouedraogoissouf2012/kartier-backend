package com.kartier.web.controller;

import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.AccepterDevisUseCase;
import com.kartier.application.port.in.ConsulterDocumentKycUseCase;
import com.kartier.application.port.in.ConsulterSituationLitigieuseUseCase;
import com.kartier.application.port.in.CountNotificationsNonLuesUseCase;
import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.in.DeciderKycUseCase;
import com.kartier.application.port.in.GetAllUsersUseCase;
import com.kartier.application.port.in.GetConversationsUseCase;
import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.in.GetDevisDemandeUseCase;
import com.kartier.application.port.in.GetMessagesUseCase;
import com.kartier.application.port.in.GetNotificationsRecuesUseCase;
import com.kartier.application.port.in.GetOrCreateConversationUseCase;
import com.kartier.application.port.in.GetPreferencesNotificationUseCase;
import com.kartier.application.port.in.GetStatistiquesPlateformeUseCase;
import com.kartier.application.port.in.ListerDossiersKycUseCase;
import com.kartier.application.port.in.ListerLitigesAdminUseCase;
import com.kartier.application.port.in.MarkNotificationsLuesUseCase;
import com.kartier.application.port.in.ModifierPreferencesNotificationUseCase;
import com.kartier.application.port.in.ProposerDevisUseCase;
import com.kartier.application.port.in.RefuserDevisUseCase;
import com.kartier.application.port.in.ResoudreLitigeUseCase;
import com.kartier.application.port.in.SendMessageUseCase;
import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.in.ToggleUserVerifieUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import com.kartier.web.pagination.PaginationHttp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP commun des neuf listes paginées (#32, ADR 0013), avec la vraie configuration de sécurité : paramètres
 * {@code taille} et {@code curseur} transmis au use case, première page de 50 quand le client ne donne rien (clients d'avant
 * #32), corps toujours un tableau, en-tête {@code X-Curseur-Suivant} seulement quand une page suit (et exposé par CORS),
 * refus 400 {@code PAGINATION_INVALIDE} sans appel du use case.
 */
@WebMvcTest(controllers = {ChatController.class, DemandeController.class, NotificationController.class, AdminController.class,
    AdminKycController.class, AdminLitigeController.class, DevisController.class})
@Import(SecurityConfig.class)
class ListesPagineesControllerTest {

    private static final UUID UTILISATEUR = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 26, 10, 15, 30, 123_456_000);
    private static final Curseur CURSEUR = new Curseur(T, UUID.fromString("3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f"));

    /** Les listes paginées, avec le rôle de jeton qu'elles exigent. */
    enum Liste {
        MES_DEMANDES("/api/v1/demandes/mes-demandes", "CLIENT"),
        DEMANDES_RECUES("/api/v1/demandes/recues", "PRESTATAIRE"),
        CONVERSATIONS("/api/v1/chat/conversations", "CLIENT"),
        MESSAGES("/api/v1/chat/conversations/" + CONVERSATION + "/messages", "CLIENT"),
        NOTIFICATIONS("/api/v1/notifications", "CLIENT"),
        COMPTES("/api/v1/admin/users", "ADMIN"),
        DOSSIERS_KYC("/api/v1/admin/kyc", "ADMIN"),
        LITIGES("/api/v1/admin/disputes", "ADMIN"),
        DEVIS("/api/v1/demandes/" + DEMANDE + "/devis", "CLIENT");

        private final String url;
        private final String role;

        Liste(String url, String role) {
            this.url = url;
            this.role = role;
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockBean private GetDemandesClientUseCase getDemandesClient;
    @MockBean private GetDemandesRecuesUseCase getDemandesRecues;
    @MockBean private GetConversationsUseCase getConversations;
    @MockBean private GetMessagesUseCase getMessages;
    @MockBean private GetNotificationsRecuesUseCase getNotifications;
    @MockBean private GetAllUsersUseCase getAllUsers;
    @MockBean private ListerDossiersKycUseCase listerDossiersKyc;
    @MockBean private ListerLitigesAdminUseCase listerLitigesAdmin;
    @MockBean private GetDevisDemandeUseCase getDevisDemande;

    // Autres dépendances des contrôleurs, sans rôle ici.
    @MockBean private CreateDemandeUseCase createDemande;
    @MockBean private UpdateDemandeStatutUseCase updateDemandeStatut;
    @MockBean private GetOrCreateConversationUseCase getOrCreateConversation;
    @MockBean private SendMessageUseCase sendMessage;
    @MockBean private SimpMessagingTemplate messagingTemplate;
    @MockBean private CountNotificationsNonLuesUseCase countNotifications;
    @MockBean private MarkNotificationsLuesUseCase markNotifications;
    @MockBean private GetPreferencesNotificationUseCase getPreferencesNotification;
    @MockBean private ModifierPreferencesNotificationUseCase modifierPreferencesNotification;
    @MockBean private ToggleUserActifUseCase toggleUserActif;
    @MockBean private ToggleUserVerifieUseCase toggleUserVerifie;
    @MockBean private GetStatistiquesPlateformeUseCase getStatistiquesPlateforme;
    @MockBean private DeciderKycUseCase deciderKyc;
    @MockBean private ConsulterDocumentKycUseCase consulterDocumentKyc;
    @MockBean private ResoudreLitigeUseCase resoudreLitige;
    @MockBean private ConsulterSituationLitigieuseUseCase consulterSituationLitigieuse;
    @MockBean private ProposerDevisUseCase proposerDevis;
    @MockBean private AccepterDevisUseCase accepterDevis;
    @MockBean private RefuserDevisUseCase refuserDevis;
    @MockBean private AuthentificationParJeton authentificationParJeton;

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("sans paramètre (clients d'avant #32) : 200, un tableau, la première page de 50, sans en-tête sur la dernière page")
    void sansParametre(Liste liste) throws Exception {
        repondre(liste, false);

        mvc.perform(requete(liste))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(header().doesNotExist(PaginationHttp.ENTETE_CURSEUR_SUIVANT));

        assertPagination(liste, Pagination.premiere());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("taille et curseur transmis au use case ; une page suit : son curseur dans X-Curseur-Suivant, corps inchangé")
    void pageSuivante(Liste liste) throws Exception {
        repondre(liste, true);

        mvc.perform(requete(liste).param("taille", "7").param("curseur", CURSEUR.ecrire()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(header().string(PaginationHttp.ENTETE_CURSEUR_SUIVANT, suivant().ecrire()));

        assertPagination(liste, new Pagination(7, CURSEUR));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("bornes acceptées : taille 1 et taille 100")
    void bornesAcceptees(Liste liste) throws Exception {
        repondre(liste, false);

        mvc.perform(requete(liste).param("taille", "100")).andExpect(status().isOk());
        assertPagination(liste, new Pagination(100, null));
        mvc.perform(requete(liste).param("taille", "1")).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("taille 0, négative ou au-delà de 100, curseur illisible ou vide : 400 PAGINATION_INVALIDE, aucun use case appelé")
    void refusPagination(Liste liste) throws Exception {
        for (String[] parametre : new String[][] {
            {"taille", "0"}, {"taille", "-1"}, {"taille", "101"}, {"curseur", "pas-un-curseur"}, {"curseur", ""}}) {
            mvc.perform(requete(liste).param(parametre[0], parametre[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAGINATION_INVALIDE"))
                .andExpect(jsonPath("$.message").value(containsString("« " + parametre[0] + " »")));
        }

        verifyNoInteractions(getDemandesClient, getDemandesRecues, getConversations, getMessages, getNotifications, getAllUsers,
            listerDossiersKyc, listerLitigesAdmin, getDevisDemande);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("taille qui n'est pas un entier (ou dépasse un int) : 400 PARAMETRE_INVALIDE, aucun use case appelé")
    void tailleNonEntiere(Liste liste) throws Exception {
        for (String taille : new String[] {"abc", "1.5", "99999999999"}) {
            mvc.perform(requete(liste).param("taille", taille))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARAMETRE_INVALIDE"));
        }

        verifyNoInteractions(getDemandesClient, getDemandesRecues, getConversations, getMessages, getNotifications, getAllUsers,
            listerDossiersKyc, listerLitigesAdmin, getDevisDemande);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Liste.class)
    @DisplayName("requête CORS du client web : X-Curseur-Suivant est exposé au navigateur, avec X-Correlation-Id")
    void enteteExposeParCors(Liste liste) throws Exception {
        repondre(liste, true);

        mvc.perform(requete(liste).header("Origin", "http://localhost:4200"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Expose-Headers", containsString(PaginationHttp.ENTETE_CURSEUR_SUIVANT)))
            .andExpect(header().string("Access-Control-Expose-Headers", containsString("X-Correlation-Id")));
    }

    private MockHttpServletRequestBuilder requete(Liste liste) {
        return get(liste.url).with(user(UTILISATEUR.toString()).roles(liste.role));
    }

    private static Curseur suivant() {
        return new Curseur(T.minusDays(1), UUID.fromString("00000000-0000-0000-0000-0000000000aa"));
    }

    /** Le use case de la liste rend une page d'un élément, suivie d'une autre ou non. */
    private void repondre(Liste liste, boolean suivie) {
        Curseur curseur = suivie ? suivant() : null;
        switch (liste) {
            case MES_DEMANDES -> when(getDemandesClient.execute(any())).thenReturn(new Tranche<>(List.of(demande()), curseur));
            case DEMANDES_RECUES -> when(getDemandesRecues.execute(any())).thenReturn(new Tranche<>(List.of(demande()), curseur));
            case CONVERSATIONS -> when(getConversations.execute(any())).thenReturn(new Tranche<>(List.of(conversation()), curseur));
            case MESSAGES -> when(getMessages.execute(any())).thenReturn(new Tranche<>(List.of(message()), curseur));
            case NOTIFICATIONS -> when(getNotifications.execute(any())).thenReturn(new Tranche<>(List.of(notification()), curseur));
            case COMPTES -> when(getAllUsers.execute(any())).thenReturn(new Tranche<>(List.of(Utilisateurs.client(UTILISATEUR)),
                curseur));
            case DOSSIERS_KYC -> when(listerDossiersKyc.execute(any())).thenReturn(new Tranche<>(List.of(dossier()), curseur));
            case LITIGES -> when(listerLitigesAdmin.execute(any())).thenReturn(new Tranche<>(List.of(litige()), curseur));
            case DEVIS -> when(getDevisDemande.execute(any())).thenReturn(new Tranche<>(List.of(devis()), curseur));
        }
    }

    /** La pagination reçue par le use case de la liste, au dernier appel. */
    private void assertPagination(Liste liste, Pagination attendue) {
        Pagination recue = switch (liste) {
            case MES_DEMANDES -> capturer(GetDemandesClientUseCase.Query.class, c -> verify(getDemandesClient).execute(c.capture()))
                .pagination();
            case DEMANDES_RECUES -> capturer(GetDemandesRecuesUseCase.Query.class,
                c -> verify(getDemandesRecues).execute(c.capture())).pagination();
            case CONVERSATIONS -> capturer(GetConversationsUseCase.Query.class, c -> verify(getConversations).execute(c.capture()))
                .pagination();
            case MESSAGES -> capturer(GetMessagesUseCase.Query.class, c -> verify(getMessages).execute(c.capture())).pagination();
            case NOTIFICATIONS -> capturer(GetNotificationsRecuesUseCase.Query.class,
                c -> verify(getNotifications).execute(c.capture())).pagination();
            case COMPTES -> capturer(Pagination.class, c -> verify(getAllUsers).execute(c.capture()));
            case DOSSIERS_KYC -> capturer(ListerDossiersKycUseCase.Query.class, c -> verify(listerDossiersKyc).execute(c.capture()))
                .pagination();
            case LITIGES -> capturer(ListerLitigesAdminUseCase.Query.class, c -> verify(listerLitigesAdmin).execute(c.capture()))
                .pagination();
            case DEVIS -> capturer(GetDevisDemandeUseCase.Query.class, c -> verify(getDevisDemande).execute(c.capture()))
                .pagination();
        };
        org.assertj.core.api.Assertions.assertThat(recue).isEqualTo(attendue);
    }

    private static <Q> Q capturer(Class<Q> type, java.util.function.Consumer<ArgumentCaptor<Q>> verification) {
        ArgumentCaptor<Q> capteur = ArgumentCaptor.forClass(type);
        verification.accept(capteur);
        return capteur.getValue();
    }

    private static Demande demande() {
        return Demande.builder().id(DEMANDE).clientId(UTILISATEUR).categorie(CategorieService.PLOMBERIE).titre("Fuite")
            .statut(StatutDemande.OUVERTE).createdAt(T).updatedAt(T).build();
    }

    private static Conversation conversation() {
        return Conversation.builder().id(CONVERSATION).clientId(UTILISATEUR).prestataireId(UUID.randomUUID()).createdAt(T).build();
    }

    private static Message message() {
        return Message.builder().id(UUID.randomUUID()).conversationId(CONVERSATION).auteurId(UTILISATEUR).contenu("Bonjour")
            .createdAt(T).build();
    }

    private static NotificationRecue notification() {
        return new NotificationRecue(UUID.randomUUID(), "Demande acceptée", "Demande acceptée : Fuite", false, T);
    }

    private static DossierKyc dossier() {
        return DossierKyc.builder().prestataireId(UUID.randomUUID()).statut(StatutKyc.PENDING)
            .cleDocument(UUID.randomUUID().toString()).typeDocument(TypeDocumentKyc.PDF).soumisLe(T).build();
    }

    private static com.kartier.domain.model.litige.Litige litige() {
        Demande demande = Litiges.demande(DEMANDE, UTILISATEUR, UUID.randomUUID(), StatutDemande.TERMINEE, T);
        return Litiges.ouvert(UUID.randomUUID(), demande, UTILISATEUR, T);
    }

    private static Devis devis() {
        return Devis.builder().id(UUID.randomUUID()).demandeId(DEMANDE).prestataireId(UUID.randomUUID()).montantXof(25_000)
            .description("Remplacement du siphon").statut(StatutDevis.PROPOSE).proposeLe(T).expireLe(T.plusDays(30)).build();
    }
}

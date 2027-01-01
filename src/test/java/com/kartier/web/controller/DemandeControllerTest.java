package com.kartier.web.controller;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase.Command;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des demandes, avec la vraie configuration de sécurité : changement de statut (#21), décidé par la
 * participation ; création et listes réservées au rôle du jeton (#24), la création étant revérifiée en base par le use case.
 */
@WebMvcTest(controllers = DemandeController.class)
@Import(SecurityConfig.class)
class DemandeControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    private static final UUID AUTRE = UUID.fromString("99999999-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private CreateDemandeUseCase createDemandeUseCase;

    @MockBean
    private GetDemandesClientUseCase getDemandesClientUseCase;

    @MockBean
    private GetDemandesRecuesUseCase getDemandesRecuesUseCase;

    @MockBean
    private UpdateDemandeStatutUseCase updateDemandeStatutUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("l'acteur transmis au use case est l'utilisateur authentifié, avec la demande et le statut demandés")
    void acteurIssuDuJeton() throws Exception {
        when(updateDemandeStatutUseCase.execute(any())).thenReturn(demande(StatutDemande.EN_COURS));

        changerStatut("EN_COURS").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("EN_COURS"));

        ArgumentCaptor<Command> commande = ArgumentCaptor.forClass(Command.class);
        verify(updateDemandeStatutUseCase).execute(commande.capture());
        assertThat(commande.getValue()).isEqualTo(
            new Command(DEMANDE, UUID.fromString(UTILISATEUR), StatutDemande.EN_COURS));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("demande inconnue ou d'autrui (même refus, #28), ou transition interdite à son rôle : 403 ACCES_REFUSE")
    void accesRefuseEn403() throws Exception {
        when(updateDemandeStatutUseCase.execute(any()))
            .thenThrow(AccesDemandeRefuseException.demandeInaccessible())
            .thenThrow(AccesDemandeRefuseException.transitionReservee(ParticipantDemande.CLIENT, StatutDemande.TERMINEE));

        changerStatut("TERMINEE")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("ACCES_REFUSE"))
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        changerStatut("TERMINEE")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCES_REFUSE"))
            .andExpect(jsonPath("$.message").value("Le client de la demande ne peut pas la terminer"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("transition inexistante : 409")
    void transitionInvalideEn409() throws Exception {
        when(updateDemandeStatutUseCase.execute(any()))
            .thenThrow(new TransitionStatutInvalideException(StatutDemande.TERMINEE, StatutDemande.OUVERTE));

        changerStatut("OUVERTE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("TRANSITION_STATUT_INVALIDE"))
            .andExpect(jsonPath("$.message").value("Cette demande est terminée : son statut ne peut plus changer"));
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        changerStatut("TERMINEE").andExpect(status().isForbidden());

        verifyNoInteractions(updateDemandeStatutUseCase);
    }

    @Test
    @WithMockUser(username = UTILISATEUR, roles = "ADMIN")
    @DisplayName("changement de statut : aucun filtre de rôle, la participation à la demande décide (domaine, #21)")
    void statutSansFiltreDeRole() throws Exception {
        when(updateDemandeStatutUseCase.execute(any())).thenThrow(AccesDemandeRefuseException.demandeInaccessible());

        changerStatut("ANNULEE")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));

        verify(updateDemandeStatutUseCase).execute(new Command(DEMANDE, UUID.fromString(UTILISATEUR), StatutDemande.ANNULEE));
    }

    @Nested
    @DisplayName("POST /api/v1/demandes (#24)")
    class Creation {

        private static final String CORPS = """
            {"prestataireId": "%s", "categorie": "PLOMBERIE", "titre": "Fuite sous l'évier",
             "description": "L'eau coule", "adresse": "Cocody", "latitude": 5.35, "longitude": -3.98,
             "clientId": "%s"}
            """.formatted(PRESTATAIRE, AUTRE);

        @Test
        @DisplayName("jeton CLIENT : 201, le client est celui du jeton (un clientId du corps est ignoré)")
        void client() throws Exception {
            when(createDemandeUseCase.execute(any())).thenReturn(demandeCreee());

            creer(user(CLIENT.toString()).roles("CLIENT"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.clientId").value(CLIENT.toString()));

            verify(createDemandeUseCase).execute(new CreateDemandeUseCase.Command(CLIENT, PRESTATAIRE,
                CategorieService.PLOMBERIE, "Fuite sous l'évier", "L'eau coule", "Cocody", 5.35, -3.98));
        }

        @ParameterizedTest(name = "jeton {0}")
        @ValueSource(strings = {"PRESTATAIRE", "ADMIN"})
        @DisplayName("jeton PRESTATAIRE ou ADMIN : 403, le use case n'est jamais appelé")
        void autreRole(String role) throws Exception {
            creer(user(PRESTATAIRE.toString()).roles(role))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Accès refusé"));

            verifyNoInteractions(createDemandeUseCase);
        }

        @Test
        @DisplayName("refus du use case (prestataire visé inaccessible) : 403 avec son message")
        void refusDuUseCase() throws Exception {
            when(createDemandeUseCase.execute(any())).thenThrow(AccesDemandeRefuseException.prestataireInaccessible());

            creer(user(CLIENT.toString()).roles("CLIENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Prestataire inaccessible"));
        }

        @Test
        @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
        void nonAuthentifie() throws Exception {
            mvc.perform(post("/api/v1/demandes").contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isForbidden());

            verifyNoInteractions(createDemandeUseCase);
        }

        @ParameterizedTest(name = "({0}, {1})")
        @CsvSource(nullValues = "absente", value = {
            "90, 180, 90.0, 180.0", "-90, -180, -90.0, -180.0", "-0.0, 0, -0.0, 0.0", "absente, absente, absente, absente"})
        @DisplayName("coordonnées aux bornes, ou absentes toutes deux : 201, transmises telles quelles au domaine (#33)")
        void coordonneesAcceptees(String latitude, String longitude, Double latitudeRecue, Double longitudeRecue) throws Exception {
            creationAppliqueLeDomaine();

            creerAvec(latitude, longitude)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.latitude").value(latitudeRecue))
                .andExpect(jsonPath("$.longitude").value(longitudeRecue));
        }

        @ParameterizedTest(name = "({0}, {1})")
        @CsvSource(nullValues = "absente", delimiter = ';', value = {
            // Juste au-delà des bornes, très loin, non finies (1e400 se lit +∞ ; « NaN » et « Infinity » sont des textes
            // que Jackson convertit en nombre), ou une coordonnée sans l'autre.
            "90.000001; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
            "-90.000001; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
            "1e400; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
            "\"NaN\"; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
            "\"-Infinity\"; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
            "0; 180.000001; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
            "0; -1e400; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
            "0; \"Infinity\"; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
            "5.35; absente; Coordonnées incomplètes : la latitude et la longitude vont ensemble",
            "absente; -3.98; Coordonnées incomplètes : la latitude et la longitude vont ensemble",
        })
        @DisplayName("coordonnée hors bornes, non finie ou seule : 400 COORDONNEES_INVALIDES, message du domaine (#33)")
        void coordonneesRefusees(String latitude, String longitude, String message) throws Exception {
            creationAppliqueLeDomaine();

            creerAvec(latitude, longitude)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("COORDONNEES_INVALIDES"))
                .andExpect(jsonPath("$.message").value(message));
        }

        @Test
        @DisplayName("coordonnée qui n'est pas un nombre : 400 VALIDATION_ECHOUEE nommant le champ, le use case n'est pas appelé (#33)")
        void coordonneeIllisible() throws Exception {
            creerAvec("\"cinq\"", "-3.98")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ECHOUEE"))
                .andExpect(jsonPath("$.message").value("Valeur invalide pour « latitude »"));

            verifyNoInteractions(createDemandeUseCase);
        }

        /** Le use case simulé construit la demande comme le vrai : la saisie HTTP atteint le domaine telle quelle. */
        private void creationAppliqueLeDomaine() {
            when(createDemandeUseCase.execute(any())).thenAnswer(appel -> {
                CreateDemandeUseCase.Command commande = appel.getArgument(0);
                return demandeCreee().toBuilder().latitude(commande.latitude()).longitude(commande.longitude()).build();
            });
        }

        /** Corps valide hors coordonnées ; une coordonnée {@code null} est absente du corps, les autres y sont écrites telles quelles. */
        private ResultActions creerAvec(String latitude, String longitude) throws Exception {
            String coordonnees = (latitude == null ? "" : ", \"latitude\": " + latitude)
                + (longitude == null ? "" : ", \"longitude\": " + longitude);
            return mvc.perform(post("/api/v1/demandes").with(user(CLIENT.toString()).roles("CLIENT"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite sous l'évier\"" + coordonnees + "}"));
        }

        private ResultActions creer(RequestPostProcessor utilisateur) throws Exception {
            return mvc.perform(post("/api/v1/demandes").with(utilisateur)
                .contentType(MediaType.APPLICATION_JSON)
                .content(CORPS));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/demandes/mes-demandes et /recues (#24)")
    class Listes {

        @Test
        @DisplayName("mes demandes : jeton CLIENT, celles du client du jeton")
        void mesDemandesClient() throws Exception {
            when(getDemandesClientUseCase.execute(new GetDemandesClientUseCase.Query(CLIENT, Pagination.premiere())))
                .thenReturn(Tranche.derniere(List.of(demandeCreee())));

            mvc.perform(get("/api/v1/demandes/mes-demandes").with(user(CLIENT.toString()).roles("CLIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DEMANDE.toString()));
        }

        @ParameterizedTest(name = "jeton {0}")
        @ValueSource(strings = {"PRESTATAIRE", "ADMIN"})
        @DisplayName("mes demandes : jeton PRESTATAIRE ou ADMIN, 403 sans appel du use case")
        void mesDemandesAutreRole(String role) throws Exception {
            mvc.perform(get("/api/v1/demandes/mes-demandes").with(user(PRESTATAIRE.toString()).roles(role)))
                .andExpect(status().isForbidden());

            verifyNoInteractions(getDemandesClientUseCase);
        }

        @Test
        @DisplayName("demandes reçues : jeton PRESTATAIRE, celles du prestataire du jeton")
        void recuesPrestataire() throws Exception {
            when(getDemandesRecuesUseCase.execute(new GetDemandesRecuesUseCase.Query(PRESTATAIRE, Pagination.premiere())))
                .thenReturn(Tranche.derniere(List.of(demandeCreee())));

            mvc.perform(get("/api/v1/demandes/recues").with(user(PRESTATAIRE.toString()).roles("PRESTATAIRE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DEMANDE.toString()));
        }

        @ParameterizedTest(name = "jeton {0}")
        @ValueSource(strings = {"CLIENT", "ADMIN"})
        @DisplayName("demandes reçues : jeton CLIENT ou ADMIN, 403 sans appel du use case")
        void recuesAutreRole(String role) throws Exception {
            mvc.perform(get("/api/v1/demandes/recues").with(user(CLIENT.toString()).roles(role)))
                .andExpect(status().isForbidden());

            verifyNoInteractions(getDemandesRecuesUseCase);
        }

        @Test
        @DisplayName("sans authentification : refusé, aucun use case appelé")
        void nonAuthentifie() throws Exception {
            mvc.perform(get("/api/v1/demandes/mes-demandes")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/demandes/recues")).andExpect(status().isForbidden());

            verifyNoInteractions(getDemandesClientUseCase, getDemandesRecuesUseCase);
        }
    }

    private static Demande demandeCreee() {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.OUVERTE)
            .build();
    }

    private ResultActions changerStatut(String statut) throws Exception {
        return mvc.perform(put("/api/v1/demandes/{id}/statut", DEMANDE)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"statut\":\"" + statut + "\"}"));
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(UUID.randomUUID())
            .prestataireId(UUID.fromString(UTILISATEUR))
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite")
            .statut(statut)
            .build();
    }
}

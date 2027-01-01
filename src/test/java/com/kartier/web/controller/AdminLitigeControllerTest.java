package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSituationLitigieuseUseCase;
import com.kartier.application.port.in.ListerLitigesAdminUseCase;
import com.kartier.application.port.in.ResoudreLitigeUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des litiges côté administration (#9) : réservé au rôle ADMIN du jeton (vérifié à nouveau en base par
 * les use cases) ; l'administrateur est celui du jeton, jamais une valeur du corps.
 */
@WebMvcTest(controllers = AdminLitigeController.class)
@Import(SecurityConfig.class)
class AdminLitigeControllerTest {

    private static final String ADMINISTRATEUR = "adadadad-0000-0000-0000-000000000001";
    private static final UUID ADMIN = UUID.fromString(ADMINISTRATEUR);
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000006");
    private static final LocalDateTime OUVERT_LE = LocalDateTime.of(2026, 12, 20, 9, 0);
    private static final String MOTIVATION = "Photos à l'appui : la fuite persiste après l'intervention.";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ResoudreLitigeUseCase resoudreLitigeUseCase;

    @MockBean
    private ListerLitigesAdminUseCase listerLitigesAdminUseCase;

    @MockBean
    private ConsulterSituationLitigieuseUseCase consulterSituationLitigieuseUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("PUT /api/v1/admin/disputes/{id}/resolve")
    class Resoudre {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("200 avec la décision ; l'administrateur est celui du jeton, un décideur glissé dans le corps est ignoré")
        void trancheAvecLAdministrateurDuJeton() throws Exception {
            when(resoudreLitigeUseCase.execute(any())).thenReturn(tranche());

            resoudre("{\"enFaveurDe\": \"PARTAGE\", \"partPrestatairePourcent\": 40, \"motivation\": \"" + MOTIVATION
                + "\", \"decideePar\": \"" + CLIENT + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESOLVED"))
                .andExpect(jsonPath("$.decision.enFaveurDe").value("PARTAGE"))
                .andExpect(jsonPath("$.decision.partPrestatairePourcent").value(40))
                .andExpect(jsonPath("$.decision.decideePar").value(ADMINISTRATEUR))
                .andExpect(jsonPath("$.decision.etape").value("ARBITRATION"));

            verify(resoudreLitigeUseCase).execute(
                new ResoudreLitigeUseCase.Command(LITIGE, ADMIN, BeneficiaireDecision.PARTAGE, 40, MOTIVATION));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("décision entière : la part absente est transmise absente")
        void decisionEntiere() throws Exception {
            when(resoudreLitigeUseCase.execute(any())).thenReturn(tranche());

            resoudre("{\"enFaveurDe\": \"CLIENT\", \"motivation\": \"" + MOTIVATION + "\"}").andExpect(status().isOk());

            verify(resoudreLitigeUseCase).execute(
                new ResoudreLitigeUseCase.Command(LITIGE, ADMIN, BeneficiaireDecision.CLIENT, null, MOTIVATION));
        }

        @ParameterizedTest(name = "corps {0}")
        @ValueSource(strings = {
            "{\"motivation\": \"Une motivation suffisante pour décider.\"}",
            "{\"enFaveurDe\": \"CLIENT\"}",
            "{\"enFaveurDe\": \"CLIENT\", \"motivation\": \"  \"}",
            "{\"enFaveurDe\": \"PERSONNE\", \"motivation\": \"Une motivation suffisante pour décider.\"}",
            "{\"enFaveurDe\": \"PARTAGE\", \"partPrestatairePourcent\": \"quarante\", \"motivation\": \"Une motivation suffisante.\"}",
        })
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("bénéficiaire ou motivation absents, bénéficiaire inconnu, part non numérique : 400, use case jamais appelé")
        void saisieInvalide(String corps) throws Exception {
            resoudre(corps).andExpect(status().isBadRequest());

            verifyNoInteractions(resoudreLitigeUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("motivation de plus de 2000 caractères : 400")
        void motivationTropLongue() throws Exception {
            resoudre("{\"enFaveurDe\": \"CLIENT\", \"motivation\": \"" + "m".repeat(2001) + "\"}").andExpect(status().isBadRequest());

            verifyNoInteractions(resoudreLitigeUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("refus du domaine : 400 (part manquante), 404 (litige inconnu), 409 (litige au stade du signalement)")
        void refusDuDomaine() throws Exception {
            String corps = "{\"enFaveurDe\": \"PARTAGE\", \"motivation\": \"" + MOTIVATION + "\"}";

            doThrow(new LitigeInvalideException("La part du prestataire est obligatoire pour un partage"))
                .when(resoudreLitigeUseCase).execute(any());
            resoudre(corps).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La part du prestataire est obligatoire pour un partage"));

            doThrow(new LitigeIntrouvableException()).when(resoudreLitigeUseCase).execute(any());
            resoudre(corps).andExpect(status().isNotFound());

            doThrow(new ConflitLitigeException(
                ConflitLitigeException.Motif.TRANSITION_IMPOSSIBLE, "la médiation doit d'abord être demandée")).when(resoudreLitigeUseCase).execute(any());
            resoudre(corps).andExpect(status().isConflict());
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"CLIENT", "PRESTATAIRE"})
        @DisplayName("un client ou un prestataire : 403, use case jamais appelé")
        void reserveAuxAdministrateurs(String role) throws Exception {
            mvc.perform(put("/api/v1/admin/disputes/{id}/resolve", LITIGE)
                    .with(user(CLIENT.toString()).roles(role))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"enFaveurDe\": \"CLIENT\", \"motivation\": \"" + MOTIVATION + "\"}"))
                .andExpect(status().isForbidden());

            verifyNoInteractions(resoudreLitigeUseCase);
        }

        private ResultActions resoudre(String corps) throws Exception {
            return mvc.perform(put("/api/v1/admin/disputes/{id}/resolve", LITIGE)
                .contentType(MediaType.APPLICATION_JSON).content(corps));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/disputes")
    class File {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("sans filtre : les litiges qui attendent un administrateur (médiation et arbitrage)")
        void parDefaut() throws Exception {
            when(listerLitigesAdminUseCase.execute(any())).thenReturn(Tranche.derniere(List.of(tranche())));

            mvc.perform(get("/api/v1/admin/disputes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(LITIGE.toString()));

            verify(listerLitigesAdminUseCase).execute(new ListerLitigesAdminUseCase.Query(ADMIN,
                Set.of(StatutLitige.MEDIATION, StatutLitige.ARBITRATION), Pagination.premiere()));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("statuts choisis, répétables ; statut inconnu : 400 avec les valeurs acceptées")
        void filtre() throws Exception {
            when(listerLitigesAdminUseCase.execute(any())).thenReturn(Tranche.derniere(List.of()));

            mvc.perform(get("/api/v1/admin/disputes").param("statut", "OPEN").param("statut", "CLOSED"))
                .andExpect(status().isOk());
            verify(listerLitigesAdminUseCase).execute(new ListerLitigesAdminUseCase.Query(ADMIN,
                Set.of(StatutLitige.OPEN, StatutLitige.CLOSED), Pagination.premiere()));

            mvc.perform(get("/api/v1/admin/disputes").param("statut", "PENDING"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ARBITRATION")));
        }

        @Test
        @WithMockUser(username = "cccccccc-0000-0000-0000-000000000001", roles = "CLIENT")
        @DisplayName("un client : 403")
        void client() throws Exception {
            mvc.perform(get("/api/v1/admin/disputes")).andExpect(status().isForbidden());

            verifyNoInteractions(listerLitigesAdminUseCase);
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/demandes/{id}/dispute-status")
    class Situation {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("fonds bloqués par un litige en cours, avec le litige et la fin du délai de signalement")
        void bloques() throws Exception {
            Litige enMediation = tranche().toBuilder().statut(StatutLitige.MEDIATION).closLe(null).arbitrageLe(null)
                .arbitrageDemandePar(null).decision(null).build();
            when(consulterSituationLitigieuseUseCase.execute(any()))
                .thenReturn(SituationLitigieuse.de(demandeTerminee(), List.of(enMediation)));

            mvc.perform(get("/api/v1/admin/demandes/{id}/dispute-status", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.etat").value("BLOQUE"))
                .andExpect(jsonPath("$.fondsBloques").value(true))
                .andExpect(jsonPath("$.litigeId").value(LITIGE.toString()))
                .andExpect(jsonPath("$.statutLitige").value("MEDIATION"))
                .andExpect(jsonPath("$.decision").value(nullValue()))
                .andExpect(jsonPath("$.finDuDelaiDeSignalement").value("2026-12-26T18:00:00"));

            verify(consulterSituationLitigieuseUseCase).execute(new ConsulterSituationLitigieuseUseCase.Query(ADMIN, DEMANDE));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("litige tranché : décision à appliquer, avec la décision")
        void decision() throws Exception {
            when(consulterSituationLitigieuseUseCase.execute(any()))
                .thenReturn(SituationLitigieuse.de(demandeTerminee(), List.of(tranche())));

            mvc.perform(get("/api/v1/admin/demandes/{id}/dispute-status", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("DECISION_A_APPLIQUER"))
                .andExpect(jsonPath("$.fondsBloques").value(false))
                .andExpect(jsonPath("$.decision.enFaveurDe").value("PARTAGE"))
                .andExpect(jsonPath("$.decision.partPrestatairePourcent").value(40));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("aucun litige : fonds libres, ni litige ni décision")
        void libres() throws Exception {
            when(consulterSituationLitigieuseUseCase.execute(any()))
                .thenReturn(SituationLitigieuse.de(demandeTerminee(), List.of()));

            mvc.perform(get("/api/v1/admin/demandes/{id}/dispute-status", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("LIBRE"))
                .andExpect(jsonPath("$.litigeId").value(nullValue()))
                .andExpect(jsonPath("$.statutLitige").value(nullValue()));
        }

        @Test
        @WithMockUser(username = "aaaaaaaa-0000-0000-0000-000000000002", roles = "PRESTATAIRE")
        @DisplayName("un prestataire : 403")
        void prestataire() throws Exception {
            mvc.perform(get("/api/v1/admin/demandes/{id}/dispute-status", DEMANDE)).andExpect(status().isForbidden());

            verifyNoInteractions(consulterSituationLitigieuseUseCase);
        }
    }

    private static Demande demandeTerminee() {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Chauffe-eau qui fuit")
            .statut(StatutDemande.TERMINEE)
            .createdAt(OUVERT_LE.minusDays(3))
            .updatedAt(OUVERT_LE.minusDays(1).plusHours(9))
            .build();
    }

    private static Litige tranche() {
        return Litige.builder()
            .id(LITIGE)
            .demandeId(DEMANDE)
            .auteurId(CLIENT)
            .roleAuteur(ParticipantDemande.CLIENT)
            .motif(MotifLitige.PRESTATION_NON_CONFORME)
            .description("Le chauffe-eau fuit toujours depuis l'intervention.")
            .statut(StatutLitige.RESOLVED)
            .ouvertLe(OUVERT_LE)
            .mediationLe(OUVERT_LE.plusHours(1))
            .mediationDemandeePar(ActeurLitige.DEFENDEUR)
            .arbitrageLe(OUVERT_LE.plusDays(4))
            .arbitrageDemandePar(ActeurLitige.AUTEUR)
            .closLe(OUVERT_LE.plusDays(5))
            .decision(new DecisionLitige(BeneficiaireDecision.PARTAGE, 40, MOTIVATION, ADMIN, OUVERT_LE.plusDays(5)))
            .build();
    }
}

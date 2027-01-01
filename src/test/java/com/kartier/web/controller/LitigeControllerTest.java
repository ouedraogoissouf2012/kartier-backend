package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterLitigeUseCase;
import com.kartier.application.port.in.EscaladerLitigeUseCase;
import com.kartier.application.port.in.ListerLitigesDemandeUseCase;
import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.application.port.in.RetirerLitigeUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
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
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des litiges côté participants (#9), avec la vraie configuration de sécurité : l'acteur vient toujours
 * du jeton, jamais du corps ; la saisie est validée avant le use case ; les refus du domaine deviennent 400, 403 ou 409.
 */
@WebMvcTest(controllers = LitigeController.class)
@Import(SecurityConfig.class)
class LitigeControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID USER = UUID.fromString(UTILISATEUR);
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000006");
    private static final UUID AUTRE = UUID.fromString("99999999-0000-0000-0000-000000000009");
    private static final LocalDateTime OUVERT_LE = LocalDateTime.of(2026, 12, 24, 10, 15, 30);
    private static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention.";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private OuvrirLitigeUseCase ouvrirLitigeUseCase;

    @MockBean
    private EscaladerLitigeUseCase escaladerLitigeUseCase;

    @MockBean
    private RetirerLitigeUseCase retirerLitigeUseCase;

    @MockBean
    private ConsulterLitigeUseCase consulterLitigeUseCase;

    @MockBean
    private ListerLitigesDemandeUseCase listerLitigesDemandeUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("POST /api/v1/disputes")
    class Ouvrir {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("201, Location et litige complet ; l'auteur est l'utilisateur du jeton, un identifiant glissé dans le corps est ignoré")
        void ouvre() throws Exception {
            when(ouvrirLitigeUseCase.execute(any())).thenReturn(ouvert());

            ouvrir("{\"demandeId\": \"" + DEMANDE + "\", \"motif\": \"PRESTATION_NON_CONFORME\", \"description\": \""
                + DESCRIPTION + "\", \"auteurId\": \"" + AUTRE + "\", \"statut\": \"RESOLVED\"}")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/disputes/" + LITIGE)))
                .andExpect(jsonPath("$.id").value(LITIGE.toString()))
                .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.auteurId").value(UTILISATEUR))
                .andExpect(jsonPath("$.roleAuteur").value("CLIENT"))
                .andExpect(jsonPath("$.motif").value("PRESTATION_NON_CONFORME"))
                .andExpect(jsonPath("$.description").value(DESCRIPTION))
                .andExpect(jsonPath("$.statut").value("OPEN"))
                .andExpect(jsonPath("$.fondsBloques").value(true))
                .andExpect(jsonPath("$.ouvertLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.mediationLe").value(nullValue()))
                .andExpect(jsonPath("$.etapeSuivante").value("MEDIATION"))
                .andExpect(jsonPath("$.escaladeAuteurPossibleLe").value("2026-12-26T10:15:30"))
                .andExpect(jsonPath("$.escaladeDefendeurPossibleLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.decision").value(nullValue()));

            verify(ouvrirLitigeUseCase).execute(
                new OuvrirLitigeUseCase.Command(DEMANDE, USER, MotifLitige.PRESTATION_NON_CONFORME, DESCRIPTION));
        }

        @ParameterizedTest(name = "corps {0}")
        @ValueSource(strings = {
            "{\"motif\": \"AUTRE\", \"description\": \"Une description suffisante.\"}",
            "{\"demandeId\": \"dddddddd-0000-0000-0000-000000000004\", \"description\": \"Une description suffisante.\"}",
            "{\"demandeId\": \"dddddddd-0000-0000-0000-000000000004\", \"motif\": \"AUTRE\"}",
            "{\"demandeId\": \"dddddddd-0000-0000-0000-000000000004\", \"motif\": \"AUTRE\", \"description\": \"   \"}",
            "{\"demandeId\": \"pas-un-uuid\", \"motif\": \"AUTRE\", \"description\": \"Une description suffisante.\"}",
            "{\"demandeId\": \"dddddddd-0000-0000-0000-000000000004\", \"motif\": \"INCONNU\", \"description\": \"Une description suffisante.\"}",
            "{demandeId: ",
        })
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("demande, motif ou description absents, identifiant ou motif invalides, corps illisible : 400, use case jamais appelé")
        void saisieInvalide(String corps) throws Exception {
            ouvrir(corps).andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));

            verifyNoInteractions(ouvrirLitigeUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un motif inconnu est expliqué par la liste des motifs acceptés")
        void motifInconnuExplique() throws Exception {
            ouvrir("{\"demandeId\": \"" + DEMANDE + "\", \"motif\": \"INCONNU\", \"description\": \"" + DESCRIPTION + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("NON_PAIEMENT")));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("description de plus de 1000 caractères : 400, use case jamais appelé")
        void descriptionTropLongue() throws Exception {
            ouvrir("{\"demandeId\": \"" + DEMANDE + "\", \"motif\": \"AUTRE\", \"description\": \"" + "a".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest());

            verifyNoInteractions(ouvrirLitigeUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("refus du domaine : 403 (tiers), 409 (litige déjà en cours), 400 (motif d'une autre partie), avec leur message")
        void refusDuDomaine() throws Exception {
            String corps = "{\"demandeId\": \"" + DEMANDE + "\", \"motif\": \"AUTRE\", \"description\": \"" + DESCRIPTION + "\"}";

            doThrow(AccesLitigeRefuseException.demandeInaccessible()).when(ouvrirLitigeUseCase).execute(any());
            ouvrir(corps).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Demande inaccessible"));

            doThrow(new ConflitLitigeException(
                ConflitLitigeException.Motif.LITIGE_EN_COURS, "Un litige est déjà en cours sur cette demande")).when(ouvrirLitigeUseCase).execute(any());
            ouvrir(corps).andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Un litige est déjà en cours sur cette demande"));

            doThrow(new LitigeInvalideException("Motif réservé au prestataire")).when(ouvrirLitigeUseCase).execute(any());
            ouvrir(corps).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Motif réservé au prestataire"));
        }

        @Test
        @DisplayName("sans jeton : refusé, use case jamais appelé")
        void sansJeton() throws Exception {
            ouvrir("{\"demandeId\": \"" + DEMANDE + "\", \"motif\": \"AUTRE\", \"description\": \"" + DESCRIPTION + "\"}")
                .andExpect(status().isForbidden());

            verifyNoInteractions(ouvrirLitigeUseCase);
        }

        private ResultActions ouvrir(String corps) throws Exception {
            return mvc.perform(post("/api/v1/disputes").contentType(MediaType.APPLICATION_JSON).content(corps));
        }
    }

    @Nested
    @DisplayName("PUT /api/v1/disputes/{id}/escalate et /withdraw")
    class Transitions {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("escalade : 200, l'acteur est l'utilisateur du jeton")
        void escalade() throws Exception {
            Litige enMediation = ouvert().toBuilder().statut(StatutLitige.MEDIATION).mediationLe(OUVERT_LE.plusHours(1))
                .mediationDemandeePar(ActeurLitige.DEFENDEUR).build();
            when(escaladerLitigeUseCase.execute(any())).thenReturn(enMediation);

            mvc.perform(put("/api/v1/disputes/{id}/escalate", LITIGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("MEDIATION"))
                .andExpect(jsonPath("$.mediationLe").value("2026-12-24T11:15:30"))
                .andExpect(jsonPath("$.mediationDemandeePar").value("DEFENDEUR"))
                .andExpect(jsonPath("$.etapeSuivante").value("ARBITRATION"))
                .andExpect(jsonPath("$.escaladeAuteurPossibleLe").value("2026-12-27T11:15:30"))
                .andExpect(jsonPath("$.escaladeDefendeurPossibleLe").value("2026-12-27T11:15:30"));

            verify(escaladerLitigeUseCase).execute(new EscaladerLitigeUseCase.Command(LITIGE, USER));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("escalade trop tôt : 409 avec la date à partir de laquelle elle sera possible")
        void escaladeTropTot() throws Exception {
            when(escaladerLitigeUseCase.execute(any())).thenThrow(new ConflitLitigeException(
                ConflitLitigeException.Motif.DELAI_NON_ECOULE, "Vous pourrez escalader ce litige à partir du 26/12/2026 à 10:15"));

            mvc.perform(put("/api/v1/disputes/{id}/escalate", LITIGE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Vous pourrez escalader ce litige à partir du 26/12/2026 à 10:15"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("retrait : 200, litige CLOSED, fonds débloqués, plus d'escalade possible")
        void retrait() throws Exception {
            when(retirerLitigeUseCase.execute(any())).thenReturn(ouvert().toBuilder().statut(StatutLitige.CLOSED)
                .closLe(OUVERT_LE.plusMinutes(5)).build());

            mvc.perform(put("/api/v1/disputes/{id}/withdraw", LITIGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CLOSED"))
                .andExpect(jsonPath("$.closLe").value("2026-12-24T10:20:30"))
                .andExpect(jsonPath("$.fondsBloques").value(false))
                .andExpect(jsonPath("$.etapeSuivante").value(nullValue()))
                .andExpect(jsonPath("$.escaladeAuteurPossibleLe").value(nullValue()));

            verify(retirerLitigeUseCase).execute(new RetirerLitigeUseCase.Command(LITIGE, USER));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("retrait par la partie mise en cause : 403 avec son message")
        void retraitRefuse() throws Exception {
            when(retirerLitigeUseCase.execute(any()))
                .thenThrow(AccesLitigeRefuseException.actionReservee(ActeurLitige.DEFENDEUR, "retirer ce litige"));

            mvc.perform(put("/api/v1/disputes/{id}/withdraw", LITIGE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Seul l'auteur du litige peut retirer ce litige"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("identifiant qui n'est pas un UUID : 400")
        void identifiantInvalide() throws Exception {
            mvc.perform(put("/api/v1/disputes/{id}/escalate", "pas-un-uuid")).andExpect(status().isBadRequest());

            verifyNoInteractions(escaladerLitigeUseCase);
        }
    }

    @Nested
    @DisplayName("lectures")
    class Lectures {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("GET /api/v1/disputes/{id} : le litige, avec sa décision s'il est tranché")
        void consulter() throws Exception {
            Litige tranche = ouvert().toBuilder().statut(StatutLitige.RESOLVED).mediationLe(OUVERT_LE.plusHours(1))
                .mediationDemandeePar(ActeurLitige.DEFENDEUR).closLe(OUVERT_LE.plusDays(1))
                .decision(new DecisionLitige(BeneficiaireDecision.PARTAGE, 40, "Accord des parties obtenu en médiation.",
                    ADMIN, OUVERT_LE.plusDays(1)))
                .build();
            when(consulterLitigeUseCase.execute(any())).thenReturn(tranche);

            mvc.perform(get("/api/v1/disputes/{id}", LITIGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESOLVED"))
                .andExpect(jsonPath("$.fondsBloques").value(false))
                .andExpect(jsonPath("$.decision.enFaveurDe").value("PARTAGE"))
                .andExpect(jsonPath("$.decision.partPrestatairePourcent").value(40))
                .andExpect(jsonPath("$.decision.motivation").value("Accord des parties obtenu en médiation."))
                .andExpect(jsonPath("$.decision.decideePar").value(ADMIN.toString()))
                .andExpect(jsonPath("$.decision.decideeLe").value("2026-12-25T10:15:30"))
                .andExpect(jsonPath("$.decision.etape").value("MEDIATION"));

            verify(consulterLitigeUseCase).execute(new ConsulterLitigeUseCase.Query(LITIGE, USER));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("GET /api/v1/demandes/{id}/disputes : la liste, dans l'ordre du use case")
        void listerParDemande() throws Exception {
            Litige second = ouvert().toBuilder().id(AUTRE).auteurId(PRESTATAIRE).roleAuteur(ParticipantDemande.PRESTATAIRE).build();
            when(listerLitigesDemandeUseCase.execute(any())).thenReturn(List.of(second, ouvert()));

            mvc.perform(get("/api/v1/demandes/{id}/disputes", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(AUTRE.toString()))
                .andExpect(jsonPath("$[0].roleAuteur").value("PRESTATAIRE"))
                .andExpect(jsonPath("$[1].id").value(LITIGE.toString()));

            verify(listerLitigesDemandeUseCase).execute(new ListerLitigesDemandeUseCase.Query(DEMANDE, USER));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("lecture par un tiers : 403")
        void tiers() throws Exception {
            when(consulterLitigeUseCase.execute(any())).thenThrow(AccesLitigeRefuseException.litigeInaccessible());

            mvc.perform(get("/api/v1/disputes/{id}", LITIGE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Litige inaccessible"));
        }
    }

    private static Litige ouvert() {
        return Litige.builder()
            .id(LITIGE)
            .demandeId(DEMANDE)
            .auteurId(USER)
            .roleAuteur(ParticipantDemande.CLIENT)
            .motif(MotifLitige.PRESTATION_NON_CONFORME)
            .description(DESCRIPTION)
            .statut(StatutLitige.OPEN)
            .ouvertLe(OUVERT_LE)
            .build();
    }
}

package com.kartier.web.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.in.GetPrestataireProfileUseCase;
import com.kartier.application.port.in.GetStatistiquesPrestataireUseCase;
import com.kartier.application.port.in.UpdateProfileUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.domain.model.statistiques.PeriodeStatistiques;
import com.kartier.domain.model.statistiques.StatistiquesPrestataire;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.kartier.domain.model.StatutDemande.ANNULEE;
import static com.kartier.domain.model.StatutDemande.EN_COURS;
import static com.kartier.domain.model.StatutDemande.OUVERTE;
import static com.kartier.domain.model.StatutDemande.TERMINEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
@Import(SecurityConfig.class)
class UserControllerTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @MockBean
    private GetPrestataireProfileUseCase getPrestataireProfileUseCase;

    @MockBean
    private UpdateProfileUseCase updateProfileUseCase;

    @MockBean
    private GetStatistiquesPrestataireUseCase getStatistiquesPrestataireUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    /**
     * {@code POST /api/v1/users/evaluations} est retirée (#7, #25) : elle laissait noter n'importe qui, sans demande,
     * hors du double aveugle. Elle répond 410 en désignant la nouvelle route, au lieu de disparaître en silence.
     */
    @Nested
    class RouteDEvaluationRetiree {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("ancienne route d'évaluation : 410 Gone, le message désigne la route de la revue ; rien n'est lu ni écrit")
        void routeRetiree() throws Exception {
            evaluer()
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410))
                .andExpect(jsonPath("$.code").value("ROUTE_RETIREE"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.message", containsString("POST /api/v1/demandes/{id}/review")));

            verifyNoInteractions(getPrestataireProfileUseCase, updateProfileUseCase, getStatistiquesPrestataireUseCase);
        }

        @Test
        @DisplayName("ancienne route d'évaluation, sans authentification : refusée comme toute route protégée")
        void nonAuthentifie() throws Exception {
            evaluer().andExpect(status().isForbidden());
        }

        private ResultActions evaluer() throws Exception {
            return mvc.perform(post("/api/v1/users/evaluations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"evalueId\":\"bbbbbbbb-0000-0000-0000-000000000002\",\"note\":5}"));
        }
    }

    /** Identifiant inconnu (#28 ; partie « 500 » de #81) : 404 typé, sur le profil public comme sur son propre profil. */
    @Nested
    class UtilisateurIntrouvable {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("GET /users/{inconnu}/profile : 404 UTILISATEUR_INTROUVABLE (500 avant #28)")
        void profilInconnu() throws Exception {
            when(getPrestataireProfileUseCase.execute(any())).thenThrow(new UtilisateurIntrouvableException());

            mvc.perform(get("/api/v1/users/{id}/profile", "bbbbbbbb-0000-0000-0000-000000000099"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("UTILISATEUR_INTROUVABLE"))
                .andExpect(jsonPath("$.message").value("Utilisateur introuvable"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("PUT /users/me d'un compte disparu : 404 UTILISATEUR_INTROUVABLE (500 avant #28)")
        void compteDuJetonDisparu() throws Exception {
            when(updateProfileUseCase.execute(any())).thenThrow(new UtilisateurIntrouvableException());

            mvc.perform(put("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON).content("{\"nom\": \"Awa\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UTILISATEUR_INTROUVABLE"));
        }
    }

    /** {@code GET /api/v1/users/me/stats} (#27) : statistiques du prestataire du jeton, par un use case. */
    @Nested
    class MesStatistiques {

        private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0);

        @Test
        @DisplayName("prestataire, sans période : tout son historique ; chaque champ du contrat, dérivés compris")
        void sansPeriode() throws Exception {
            repondre(FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, FIN),
                new DemandesParStatut(OUVERTE, 2, 0),
                new DemandesParStatut(EN_COURS, 3, 60_000),
                new DemandesParStatut(TERMINEE, 11, 250_000),
                new DemandesParStatut(ANNULEE, 1, 15_000));

            stats(null, "PRESTATAIRE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periode").value("tout"))
                .andExpect(jsonPath("$.debut").value((Object) null))
                .andExpect(jsonPath("$.fin").value("2026-12-26T10:00:00"))
                .andExpect(jsonPath("$.totalDemandes").value(17))
                .andExpect(jsonPath("$.demandesEnAttente").value(2))
                .andExpect(jsonPath("$.demandesAcceptees").value(14))
                .andExpect(jsonPath("$.demandesEnCours").value(3))
                .andExpect(jsonPath("$.demandesTerminees").value(11))
                .andExpect(jsonPath("$.demandesAnnulees").value(1))
                .andExpect(jsonPath("$.tauxAcceptation").value(93))
                .andExpect(jsonPath("$.montantDevisAcceptesXof").value(310_000));

            verify(getStatistiquesPrestataireUseCase).execute(
                new GetStatistiquesPrestataireUseCase.Query(UUID.fromString(UTILISATEUR), PeriodeStatistiques.TOUT));
        }

        @Test
        @DisplayName("contrat : exactement ces champs ; demandesRefusees n'existe plus (un refus ne se distingue pas d'une annulation, #56)")
        void champsDuContrat() throws Exception {
            repondre(FenetreStatistiques.finissantA(PeriodeStatistiques.TRENTE_JOURS, FIN), new DemandesParStatut(TERMINEE, 1, 0));

            String corps = stats("30j", "PRESTATAIRE").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

            List<String> champs = new ArrayList<>();
            json.readTree(corps).fieldNames().forEachRemaining(champs::add);
            assertThat(champs).containsExactlyInAnyOrder("periode", "debut", "fin", "totalDemandes", "demandesEnAttente",
                "demandesAcceptees", "demandesEnCours", "demandesTerminees", "demandesAnnulees", "tauxAcceptation",
                "montantDevisAcceptesXof");
            JsonNode racine = json.readTree(corps);
            assertThat(racine.get("debut").asText()).isEqualTo("2026-11-26T10:00:00");
            assertThat(racine.get("tauxAcceptation").isInt()).as("entier, comme le lisent les clients").isTrue();
        }

        @ParameterizedTest(name = "« {0} »")
        @CsvSource({"tout, TOUT", "7j, SEPT_JOURS", "30j, TRENTE_JOURS", "90j, QUATRE_VINGT_DIX_JOURS"})
        @DisplayName("chaque période acceptée est transmise au use case, et rendue sous son code")
        void periodes(String code, PeriodeStatistiques periode) throws Exception {
            repondre(FenetreStatistiques.finissantA(periode, FIN));

            stats(code, "PRESTATAIRE").andExpect(status().isOk()).andExpect(jsonPath("$.periode").value(code));

            verify(getStatistiquesPrestataireUseCase).execute(
                new GetStatistiquesPrestataireUseCase.Query(UUID.fromString(UTILISATEUR), periode));
        }

        @Test
        @DisplayName("période vide (?periode=) : la période par défaut, tout")
        void periodeVide() throws Exception {
            repondre(FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, FIN));

            stats("", "PRESTATAIRE").andExpect(status().isOk()).andExpect(jsonPath("$.periode").value("tout"));
        }

        @Test
        @DisplayName("aucune demande tranchée : taux d'acceptation null (et non 0 %), compteurs à zéro")
        void tauxAbsent() throws Exception {
            repondre(FenetreStatistiques.finissantA(PeriodeStatistiques.SEPT_JOURS, FIN), new DemandesParStatut(OUVERTE, 4, 0));

            stats("7j", "PRESTATAIRE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tauxAcceptation").value((Object) null))
                .andExpect(jsonPath("$.demandesEnAttente").value(4))
                .andExpect(jsonPath("$.totalDemandes").value(4))
                .andExpect(jsonPath("$.demandesAcceptees").value(0));
        }

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {"1an", "30", "TOUT", "<script>"})
        @DisplayName("période inconnue : 400 avec les valeurs acceptées, sans la valeur reçue ; use case non appelé")
        void periodeInconnue(String code) throws Exception {
            stats(code, "PRESTATAIRE")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Période invalide : valeurs acceptées tout, 7j, 30j, 90j"));

            verify(getStatistiquesPrestataireUseCase, never()).execute(any());
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"CLIENT", "ADMIN"})
        @DisplayName("jeton d'un autre rôle : 403 « Accès refusé », avant tout examen de la période ; use case non appelé")
        void autreRole(String role) throws Exception {
            stats(null, role).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Accès refusé"));
            stats("1an", role).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Accès refusé"));

            verifyNoInteractions(getStatistiquesPrestataireUseCase);
        }

        @Test
        @DisplayName("sans authentification : 403, use case non appelé")
        void nonAuthentifie() throws Exception {
            mvc.perform(get("/api/v1/users/me/stats")).andExpect(status().isForbidden());

            verifyNoInteractions(getStatistiquesPrestataireUseCase);
        }

        private void repondre(FenetreStatistiques fenetre, DemandesParStatut... releve) {
            when(getStatistiquesPrestataireUseCase.execute(any()))
                .thenReturn(StatistiquesPrestataire.calculer(fenetre, List.of(releve)));
        }

        private ResultActions stats(String periode, String role) throws Exception {
            MockHttpServletRequestBuilder requete = get("/api/v1/users/me/stats").with(user(UTILISATEUR).roles(role));
            if (periode != null) {
                requete = requete.param("periode", periode);
            }
            return mvc.perform(requete);
        }
    }
}

package com.kartier.web.controller;

import com.kartier.application.port.in.GetDernierePositionUseCase;
import com.kartier.application.port.in.PublierPositionUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.vo.GeoLocation;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du suivi GPS (#11), avec la vraie configuration de sécurité : l'acteur vient toujours du jeton, jamais
 * du corps ; seules la latitude et la longitude sont lues ; les refus du domaine deviennent 400, 403, 409 ou 429 ; la
 * réponse ne contient que les champs du contrat et n'est jamais mise en cache.
 */
@WebMvcTest(controllers = SuiviController.class)
@Import(SecurityConfig.class)
class SuiviControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID USER = UUID.fromString(UTILISATEUR);
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID AUTRE = UUID.fromString("99999999-0000-0000-0000-000000000009");
    private static final LocalDateTime RECUE_LE = LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_000);
    private static final PositionSuivi POSITION = new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), RECUE_LE);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private PublierPositionUseCase publierPosition;

    @MockBean
    private GetDernierePositionUseCase getDernierePosition;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("POST /api/v1/tracking/{demandeId}/position")
    class Publier {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("201 avec la position ; l'auteur est l'utilisateur du jeton ; les champs glissés dans le corps sont ignorés")
        void publie() throws Exception {
            when(publierPosition.execute(any())).thenReturn(POSITION);

            publier("{\"latitude\": 5.3364, \"longitude\": -4.0267, \"prestataireId\": \"" + AUTRE + "\","
                + " \"userId\": \"" + AUTRE + "\", \"recueLe\": \"2030-01-01T00:00:00\", \"precision\": 3.5}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.latitude").value(5.3364))
                .andExpect(jsonPath("$.longitude").value(-4.0267))
                .andExpect(jsonPath("$.recueLe").value("2026-12-25T09:30:15.123456"))
                .andExpect(jsonPath("$.length()").value(4));

            verify(publierPosition).execute(new PublierPositionUseCase.Command(DEMANDE, USER, 5.3364, -4.0267));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("coordonnées entières : acceptées (un client peut envoyer 5 au lieu de 5.0)")
        void coordonneesEntieres() throws Exception {
            when(publierPosition.execute(any())).thenReturn(POSITION);

            publier("{\"latitude\": 5, \"longitude\": -4}").andExpect(status().isCreated());

            verify(publierPosition).execute(new PublierPositionUseCase.Command(DEMANDE, USER, 5.0, -4.0));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "{\"longitude\": -4.0267}",
            "{\"latitude\": 5.3364}",
            "{\"latitude\": null, \"longitude\": -4.0267}",
            "{\"latitude\": \"cinq\", \"longitude\": -4.0267}",
            "{\"latitude\": NaN, \"longitude\": -4.0267}",
            "{}",
            "pas du json",
        })
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("latitude ou longitude absente, nulle ou non numérique, corps illisible : 400, use case jamais appelé")
        void saisieInvalide(String corps) throws Exception {
            publier(corps)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

            verifyNoInteractions(publierPosition);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("coordonnées hors bornes, refusées par le domaine : 400 avec son message")
        void horsBornes() throws Exception {
            when(publierPosition.execute(any())).thenThrow(
                new CoordonneesInvalidesException("Latitude invalide : un nombre compris entre -90 et 90 est attendu"));

            publier("{\"latitude\": 91, \"longitude\": -4.0267}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Latitude invalide : un nombre compris entre -90 et 90 est attendu"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("tiers ou client : 403 avec le message du domaine")
        void accesRefuse() throws Exception {
            when(publierPosition.execute(any())).thenThrow(AccesSuiviRefuseException.publicationReserveeAuPrestataire());

            publier("{\"latitude\": 5.3364, \"longitude\": -4.0267}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Seul le prestataire de la demande publie sa position"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("demande hors intervention : 409")
        void horsIntervention() throws Exception {
            when(publierPosition.execute(any())).thenThrow(new ConflitSuiviException(StatutDemande.TERMINEE));

            publier("{\"latitude\": 5.3364, \"longitude\": -4.0267}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUIVI_HORS_INTERVENTION"))
                .andExpect(jsonPath("$.message").value("Le suivi n'est possible que pendant l'intervention : cette demande est terminée"));
        }

        @ParameterizedTest(name = "attente {0} ns ⇒ Retry-After {1}")
        @CsvSource({
            "2000000000, 2",
            "1000, 1",
            "1000000001, 2",
        })
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("trop fréquente : 429 et Retry-After en secondes entières, arrondi au-dessus")
        void tropFrequente(long attenteNanos, String retryAfter) throws Exception {
            when(publierPosition.execute(any())).thenThrow(new PublicationTropFrequenteException(Duration.ofSeconds(2), Duration.ofNanos(attenteNanos)));

            publier("{\"latitude\": 5.3364, \"longitude\": -4.0267}")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, retryAfter))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(
                    "Une position a déjà été reçue pour cette demande il y a moins de 2 s : réessayez dans quelques instants"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("identifiant de demande qui n'est pas un UUID : 400")
        void identifiantInvalide() throws Exception {
            mvc.perform(post("/api/v1/tracking/{id}/position", "pas-un-uuid")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"latitude\": 5.3364, \"longitude\": -4.0267}"))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(publierPosition);
        }

        private ResultActions publier(String corps) throws Exception {
            return mvc.perform(post("/api/v1/tracking/{id}/position", DEMANDE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/tracking/{demandeId}/position")
    class Lire {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("200 avec la dernière position, pour l'utilisateur du jeton, jamais mise en cache")
        void derniere() throws Exception {
            when(getDernierePosition.execute(any())).thenReturn(Optional.of(POSITION));

            mvc.perform(get("/api/v1/tracking/{id}/position", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.latitude").value(5.3364))
                .andExpect(jsonPath("$.longitude").value(-4.0267))
                .andExpect(jsonPath("$.recueLe").value("2026-12-25T09:30:15.123456"))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

            verify(getDernierePosition).execute(new GetDernierePositionUseCase.Query(DEMANDE, USER));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("aucune position visible (pas encore publiée, expirée, intervention finie) : 204 sans corps")
        void aucune() throws Exception {
            when(getDernierePosition.execute(any())).thenReturn(Optional.empty());

            mvc.perform(get("/api/v1/tracking/{id}/position", DEMANDE))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("prestataire, tiers ou demande inexistante : 403")
        void accesRefuse() throws Exception {
            when(getDernierePosition.execute(any())).thenThrow(AccesSuiviRefuseException.demandeInaccessible());

            mvc.perform(get("/api/v1/tracking/{id}/position", DEMANDE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        }
    }

    @Test
    @DisplayName("sans jeton : refusé avant tout use case")
    void sansJeton() throws Exception {
        mvc.perform(post("/api/v1/tracking/{id}/position", DEMANDE)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\": 5.3364, \"longitude\": -4.0267}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/tracking/{id}/position", DEMANDE)).andExpect(status().isForbidden());

        verifyNoInteractions(publierPosition, getDernierePosition);
    }
}

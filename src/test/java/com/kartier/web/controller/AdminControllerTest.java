package com.kartier.web.controller;

import com.kartier.application.port.in.GetAllUsersUseCase;
import com.kartier.application.port.in.GetStatistiquesPlateformeUseCase;
import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.in.ToggleUserVerifieUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesUtilisateurRefuseException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Administration des comptes, avec la vraie configuration de sécurité : les refus des bascules sont typés (#28). Avant
 * #28, un compte inconnu et un compte administrateur répondaient 500 (constaté par l'e2e de la PR frontend #38).
 */
@WebMvcTest(controllers = AdminController.class)
@Import(SecurityConfig.class)
class AdminControllerTest {

    private static final String ADMINISTRATEUR = "aaaaaaaa-0000-0000-0000-0000000000ad";
    private static final UUID CIBLE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000028");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetAllUsersUseCase getAllUsersUseCase;

    @MockBean
    private ToggleUserActifUseCase toggleUserActifUseCase;

    @MockBean
    private ToggleUserVerifieUseCase toggleUserVerifieUseCase;

    @MockBean
    private GetStatistiquesPlateformeUseCase getStatistiquesPlateformeUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"toggle-actif", "toggle-verifie"})
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("compte inconnu : 404 UTILISATEUR_INTROUVABLE, sans l'identifiant dans le message")
    void compteInconnu(String bascule) throws Exception {
        when(toggleUserActifUseCase.execute(any())).thenThrow(new UtilisateurIntrouvableException());
        when(toggleUserVerifieUseCase.execute(any())).thenThrow(new UtilisateurIntrouvableException());

        mvc.perform(put("/api/v1/admin/users/{id}/" + bascule, CIBLE))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.code").value("UTILISATEUR_INTROUVABLE"))
            .andExpect(jsonPath("$.message").value("Utilisateur introuvable"))
            .andExpect(jsonPath("$.correlationId").isNotEmpty())
            .andExpect(header().exists("X-Correlation-Id"));
    }

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("désactiver un administrateur : 403 ACCES_REFUSE avec un message présentable")
    void administrateurNonModifiable() throws Exception {
        when(toggleUserActifUseCase.execute(any())).thenThrow(AccesUtilisateurRefuseException.administrateurNonModifiable());

        mvc.perform(put("/api/v1/admin/users/{id}/toggle-actif", CIBLE))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCES_REFUSE"))
            .andExpect(jsonPath("$.message").value("Le statut d'un administrateur ne peut pas être modifié"));
    }

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("identifiant qui n'est pas un UUID : 400 PARAMETRE_INVALIDE, aucun use case appelé")
    void identifiantMalForme() throws Exception {
        mvc.perform(put("/api/v1/admin/users/{id}/toggle-actif", "pas-un-uuid"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PARAMETRE_INVALIDE"));

        verifyNoInteractions(toggleUserActifUseCase);
    }

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "CLIENT")
    @DisplayName("jeton d'un autre rôle : 403 ACCES_REFUSE, aucun use case appelé")
    void autreRole() throws Exception {
        mvc.perform(put("/api/v1/admin/users/{id}/toggle-actif", CIBLE))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCES_REFUSE"))
            .andExpect(jsonPath("$.message").value("Accès refusé"));

        verifyNoInteractions(toggleUserActifUseCase);
    }
}

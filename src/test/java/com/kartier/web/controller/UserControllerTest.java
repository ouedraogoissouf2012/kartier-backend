package com.kartier.web.controller;

import com.kartier.application.port.in.GetPrestataireProfileUseCase;
import com.kartier.application.port.in.UpdateProfileUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.security.JwtAdapter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code POST /api/v1/users/evaluations} est retirée (#7, #25) : elle laissait noter n'importe qui, sans demande,
 * hors du double aveugle. Elle répond 410 en désignant la nouvelle route, au lieu de disparaître en silence.
 */
@WebMvcTest(controllers = UserController.class)
@Import(SecurityConfig.class)
class UserControllerTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetPrestataireProfileUseCase getPrestataireProfileUseCase;

    @MockBean
    private UpdateProfileUseCase updateProfileUseCase;

    @MockBean
    private DemandeJpaRepository demandeJpaRepository;

    @MockBean
    private JwtAdapter jwtAdapter;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("ancienne route d'évaluation : 410 Gone, le message désigne la route de la revue ; rien n'est lu ni écrit")
    void routeRetiree() throws Exception {
        evaluer()
            .andExpect(status().isGone())
            .andExpect(jsonPath("$.status").value(410))
            .andExpect(jsonPath("$.message", containsString("POST /api/v1/demandes/{id}/review")));

        verifyNoInteractions(getPrestataireProfileUseCase, updateProfileUseCase, demandeJpaRepository);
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

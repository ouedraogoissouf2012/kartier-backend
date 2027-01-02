package com.kartier.web.controller;

import com.kartier.application.port.in.LoginUserUseCase;
import com.kartier.application.port.in.RegisterUserUseCase;
import com.kartier.application.port.in.RegisterUserUseCase.Command;
import com.kartier.application.port.in.RegisterUserUseCase.Result;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import com.kartier.application.securite.GardeTentativesConnexion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP de l'inscription, avec la vraie configuration de sécurité (endpoint public) et le vrai
 * gestionnaire d'erreurs ; seuls les use cases et l'adapter JWT sont simulés.
 */
@WebMvcTest(controllers = AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    private static final String INSCRIPTION = "/api/v1/auth/register";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private RegisterUserUseCase registerUserUseCase;

    @MockBean
    private LoginUserUseCase loginUserUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    /**
     * Le contrôleur dépend de la garde depuis #35. Elle est simulée ici : aucun test de cette classe ne passe par
     * la connexion. La limitation elle-même est éprouvée par {@code AuthControllerLimitationTest}.
     */
    @MockBean
    private GardeTentativesConnexion gardeTentativesConnexion;

    @Test
    @DisplayName("role=ADMIN : 400 avec les valeurs acceptées, et le use case n'est jamais appelé (#20)")
    void administrateurRefuse() throws Exception {
        inscrire(corps("\"ADMIN\""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value(containsString("CLIENT, PRESTATAIRE")))
            .andExpect(jsonPath("$.message").value(not(containsString("ADMIN"))));

        verifyNoInteractions(registerUserUseCase);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("rôle ouvert à l'inscription : 201 et le use case reçoit ce rôle")
    void roleOuvertAccepte(String role) throws Exception {
        UUID id = UUID.randomUUID();
        when(registerUserUseCase.execute(any())).thenReturn(
            new Result("jeton", id.toString(), "Awa Cliente", "awa@example.test", UserRole.valueOf(role)));

        inscrire(corps("\"" + role + "\""))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value(role))
            .andExpect(jsonPath("$.userId").value(id.toString()));

        ArgumentCaptor<Command> commande = ArgumentCaptor.forClass(Command.class);
        verify(registerUserUseCase).execute(commande.capture());
        assertThat(commande.getValue().role()).isEqualTo(UserRole.valueOf(role));
        assertThat(commande.getValue().email()).isEqualTo("awa@example.test");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"SUPERUSER\"", "\"client\"", "42", "2"})
    @DisplayName("rôle inconnu, mal écrit ou numérique (« 2 » désignait ADMIN par son rang avant #20) : 400, use case jamais appelé")
    void roleInconnuRefuse(String role) throws Exception {
        inscrire(corps(role)).andExpect(status().isBadRequest());

        verifyNoInteractions(registerUserUseCase);
    }

    @Test
    @DisplayName("rôle absent : 400, le use case n'est jamais appelé")
    void roleAbsentRefuse() throws Exception {
        inscrire(corps("null"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("rôle est obligatoire")));

        verifyNoInteractions(registerUserUseCase);
    }

    @Test
    @DisplayName("si le use case refuse le rôle (défense en profondeur), la réponse est 400")
    void refusDuUseCaseEn400() throws Exception {
        when(registerUserUseCase.execute(any())).thenThrow(new RoleInscriptionInterditException(UserRole.ADMIN));

        inscrire(corps("\"CLIENT\""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400));
    }

    private ResultActions inscrire(String json) throws Exception {
        return mvc.perform(post(INSCRIPTION).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String corps(String roleJson) {
        return """
            {"nom":"Awa Cliente","email":"awa@example.test","telephone":"0700000002",
             "password":"secret123-conforme","role":%s}
            """.formatted(roleJson);
    }
}

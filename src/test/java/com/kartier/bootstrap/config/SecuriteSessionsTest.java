package com.kartier.bootstrap.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.LoginUserUseCase;
import com.kartier.application.port.in.RegisterUserUseCase;
import com.kartier.application.port.in.VerifierSessionUseCase;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import com.kartier.application.securite.GardeTentativesConnexion;
import com.kartier.infrastructure.security.JwtAdapter;
import com.kartier.application.securite.LimiteurTentativesConnexion;
import com.kartier.web.controller.AuthController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Révocation des sessions (#29) avec la vraie configuration de sécurité, le vrai filtre JWT, le vrai {@link JwtAdapter} et
 * de vrais jetons signés ; seule la décision de session ({@link VerifierSessionUseCase}, relue en base dans l'application)
 * est simulée. Les refus suivent le contrat des erreurs (ADR 0009) sur un endpoint protégé, sans empêcher la connexion.
 */
@WebMvcTest(controllers = {AuthController.class, SecuriteSessionsTest.ControleurDeTest.class})
// La garde et le limiteur de #35 sont importés pour de vrai, avec l'horloge du projet : une garde simulée
// n'exécuterait pas la connexion qu'elle entoure, et la vérification de l'appel au use case ne tiendrait plus.
@Import({SecurityConfig.class, AuthentificationParJeton.class, JwtAdapter.class, HorlogeConfig.class,
    LimiteurTentativesConnexion.class, GardeTentativesConnexion.class, SecuriteSessionsTest.ControleurDeTest.class})
class SecuriteSessionsTest {

    private static final User AWA = Utilisateurs.client(UUID.fromString("cccccccc-0000-0000-0000-000000000029"));

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtAdapter jwt;

    @Autowired
    private ObjectMapper json;

    @MockBean
    private VerifierSessionUseCase verifierSession;

    @MockBean
    private LoginUserUseCase loginUserUseCase;

    @MockBean
    private RegisterUserUseCase registerUserUseCase;

    @RestController
    @RequestMapping("/api/v1/test-session")
    static class ControleurDeTest {

        /** Ce que voit un contrôleur : le nom (identifiant) et les autorités de l'utilisateur authentifié. */
        @GetMapping("/moi")
        String moi(Authentication auth) {
            return auth.getName() + " " + auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        }

        @GetMapping("/prestataire")
        @PreAuthorize("hasRole('PRESTATAIRE')")
        String prestataire() {
            return "ok";
        }
    }

    @Test
    @DisplayName("jeton admis : le contrôleur voit le titulaire et son rôle ; la session est vérifiée avec la version du jeton")
    void jetonAdmis() throws Exception {
        String corps = moi(jwt.generateToken(AWA)).andExpect(status().isOk()).andReturn().getResponse()
            .getContentAsString(StandardCharsets.UTF_8);

        assertThat(corps).isEqualTo(AWA.getId() + " [ROLE_CLIENT]");
        verify(verifierSession).execute(new VerifierSessionUseCase.Query(AWA.getId(), UserRole.CLIENT, AWA.getVersionJetons()));
    }

    @Test
    @DisplayName("compte désactivé : 403 COMPTE_DESACTIVE au format de l'API (code, message, corrélation), contrôleur non atteint")
    void compteDesactive() throws Exception {
        doThrow(new CompteDesactiveException()).when(verifierSession).execute(any());

        JsonNode erreur = erreur(moi(jwt.generateToken(AWA)), 403, "COMPTE_DESACTIVE");

        assertThat(erreur.get("message").asText()).isEqualTo("Compte désactivé");
    }

    @Test
    @DisplayName("jeton révoqué (réactivation, autre rôle, jeton antérieur) : 401 SESSION_REVOQUEE avec le défi Bearer")
    void jetonRevoque() throws Exception {
        doThrow(new SessionRevoqueeException()).when(verifierSession).execute(any());

        ResultActions reponse = moi(jwt.generateToken(AWA))
            .andExpect(header().string("WWW-Authenticate", "Bearer error=\"invalid_token\""));

        assertThat(erreur(reponse, 401, "SESSION_REVOQUEE").get("message").asText())
            .isEqualTo("Session révoquée : veuillez vous reconnecter");
    }

    @Test
    @DisplayName("endpoint public avec un jeton refusé : la connexion reste possible (les clients joignent toujours leur jeton)")
    void connexionPossibleAvecUnJetonRefuse() throws Exception {
        doThrow(new CompteDesactiveException()).when(verifierSession).execute(any());
        when(loginUserUseCase.execute(any())).thenReturn(
            new LoginUserUseCase.Result("nouveau-jeton", AWA.getId().toString(), AWA.getNom(), AWA.getEmail(), UserRole.CLIENT));

        mvc.perform(post("/api/v1/auth/login")
                .header("Authorization", "Bearer " + jwt.generateToken(AWA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"awa@example.test\", \"password\": \"secret123\"}"))
            .andExpect(status().isOk());
        verify(loginUserUseCase).execute(new LoginUserUseCase.Command("awa@example.test", "secret123"));
    }

    @Test
    @DisplayName("sans jeton, ou jeton illisible : réponse inchangée (403 sans corps, #90), aucune lecture en base")
    void sansJetonInchange() throws Exception {
        MvcResult sansJeton = mvc.perform(get("/api/v1/test-session/moi")).andExpect(status().isForbidden()).andReturn();
        MvcResult illisible = moi("jeton-invalide").andExpect(status().isForbidden()).andReturn();

        assertThat(sansJeton.getResponse().getContentAsString()).isEmpty();
        assertThat(illisible.getResponse().getContentAsString()).isEmpty();
        verifyNoInteractions(verifierSession);
    }

    @Test
    @DisplayName("panne pendant la vérification : 500 ERREUR_INTERNE au format de l'API, jamais une requête authentifiée")
    void panneDeLaBase() throws Exception {
        doThrow(new DataAccessResourceFailureException("base injoignable")).when(verifierSession).execute(any());

        JsonNode erreur = erreur(moi(jwt.generateToken(AWA)), 500, "ERREUR_INTERNE");

        assertThat(erreur.get("message").asText()).doesNotContain("base");
    }

    @Test
    @DisplayName("session admise d'un autre rôle : @PreAuthorize refuse toujours (403 ACCES_REFUSE)")
    void roleToujoursControle() throws Exception {
        erreur(mvc.perform(get("/api/v1/test-session/prestataire").header("Authorization", "Bearer " + jwt.generateToken(AWA))),
            403, "ACCES_REFUSE");
    }

    private ResultActions moi(String jeton) throws Exception {
        return mvc.perform(get("/api/v1/test-session/moi").header("Authorization", "Bearer " + jeton));
    }

    private JsonNode erreur(ResultActions reponse, int statut, String code) throws Exception {
        MvcResult resultat = reponse.andExpect(status().is(statut)).andReturn();
        JsonNode corps = json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(corps.get("status").asInt()).isEqualTo(statut);
        assertThat(corps.get("code").asText()).isEqualTo(code);
        assertThat(corps.get("correlationId").asText()).isEqualTo(resultat.getResponse().getHeader("X-Correlation-Id"));
        return corps;
    }
}

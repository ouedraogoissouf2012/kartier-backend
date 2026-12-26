package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeTrustScoreUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.model.trustscore.ResultatMetrique;
import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrat HTTP de {@code GET /api/v1/prestataires/{id}/trust-score} (#6), avec la vraie configuration de sécurité. */
@WebMvcTest(controllers = TrustScoreController.class)
@Import(SecurityConfig.class)
class TrustScoreControllerTest {

    private static final String LECTEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ComputeTrustScoreUseCase computeTrustScoreUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("score calculé : score, couverture et détail de chaque métrique, dans l'ordre de la formule")
    void scoreCalcule() throws Exception {
        when(computeTrustScoreUseCase.execute(PRESTATAIRE)).thenReturn(new TrustScore(StatutTrustScore.CALCULE, 85, List.of(
            ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4),
            ResultatMetrique.disponible(COMPLETION, new BigDecimal("80.0"), 5),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES))));

        lire(PRESTATAIRE)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.prestataireId").value(PRESTATAIRE.toString()))
            .andExpect(jsonPath("$.statut").value("CALCULE"))
            .andExpect(jsonPath("$.score").value(85))
            .andExpect(jsonPath("$.couverture").value(70))
            .andExpect(jsonPath("$.metriques", hasSize(5)))
            .andExpect(jsonPath("$.metriques[0].code").value("NOTE"))
            .andExpect(jsonPath("$.metriques[0].poids").value(30))
            .andExpect(jsonPath("$.metriques[0].statut").value("DISPONIBLE"))
            .andExpect(jsonPath("$.metriques[0].valeur").value(81.3))
            .andExpect(jsonPath("$.metriques[0].observations").value(4))
            .andExpect(jsonPath("$.metriques[1].code").value("COMPLETION"))
            .andExpect(jsonPath("$.metriques[1].poids").value(25))
            .andExpect(jsonPath("$.metriques[1].valeur").value(80.0))
            .andExpect(jsonPath("$.metriques[1].observations").value(5))
            .andExpect(jsonPath("$.metriques[2].code").value("TEMPS_REPONSE"))
            .andExpect(jsonPath("$.metriques[2].poids").value(15))
            .andExpect(jsonPath("$.metriques[2].statut").value("INDISPONIBLE"))
            .andExpect(jsonPath("$.metriques[2].valeur").value(nullValue()))
            .andExpect(jsonPath("$.metriques[2].observations").value(nullValue()))
            .andExpect(jsonPath("$.metriques[3].code").value("VERIFICATION"))
            .andExpect(jsonPath("$.metriques[3].valeur").value(100.0))
            .andExpect(jsonPath("$.metriques[4].code").value("LITIGES"))
            .andExpect(jsonPath("$.metriques[4].statut").value("INDISPONIBLE"));

        verify(computeTrustScoreUseCase).execute(PRESTATAIRE);
    }

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("score non calculé : statut NON_CALCULE, score null, couverture 0 ; les observations restent visibles")
    void scoreNonCalcule() throws Exception {
        when(computeTrustScoreUseCase.execute(PRESTATAIRE)).thenReturn(new TrustScore(StatutTrustScore.NON_CALCULE, null, List.of(
            ResultatMetrique.insuffisant(NOTE, 2),
            ResultatMetrique.insuffisant(COMPLETION, 0),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES))));

        lire(PRESTATAIRE)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("NON_CALCULE"))
            .andExpect(jsonPath("$.score").value(nullValue()))
            .andExpect(jsonPath("$.couverture").value(0))
            .andExpect(jsonPath("$.metriques[0].statut").value("INSUFFISANT"))
            .andExpect(jsonPath("$.metriques[0].valeur").value(nullValue()))
            .andExpect(jsonPath("$.metriques[0].observations").value(2));
    }

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("prestataire inconnu (ou compte qui n'est pas prestataire) : 404")
    void introuvable() throws Exception {
        when(computeTrustScoreUseCase.execute(PRESTATAIRE)).thenThrow(new PrestataireIntrouvableException(PRESTATAIRE));

        lire(PRESTATAIRE)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.message").value("Prestataire introuvable"));
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        lire(PRESTATAIRE).andExpect(status().isForbidden());

        verifyNoInteractions(computeTrustScoreUseCase);
    }

    private ResultActions lire(UUID prestataire) throws Exception {
        return mvc.perform(get("/api/v1/prestataires/{id}/trust-score", prestataire));
    }
}

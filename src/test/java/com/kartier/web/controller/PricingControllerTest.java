package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeSurgePricingUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.QuartierIntrouvableException;
import com.kartier.domain.model.surge.GrilleSurge;
import com.kartier.domain.model.surge.SurgePricing;
import com.kartier.domain.model.surge.TensionQuartier;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrat HTTP de {@code GET /api/v1/pricing/surge?quartier_id=…} (#14), avec la vraie configuration de sécurité. */
@WebMvcTest(controllers = PricingController.class)
@Import(SecurityConfig.class)
class PricingControllerTest {

    private static final String LECTEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID QUARTIER = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ComputeSurgePricingUseCase computeSurgePricingUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = LECTEUR, roles = "CLIENT")
    @DisplayName("200 : multiplicateur, palier, plafond, comptes, ratio, fenêtre et grille appliquée, pour le quartier demandé")
    void surge() throws Exception {
        when(computeSurgePricingUseCase.execute(QUARTIER)).thenReturn(SurgePricing.calculer(
            new TensionQuartier(QUARTIER, "Angré", "Abidjan", 13, 2), FIN.minusHours(24), FIN, GrilleSurge.REFERENCE));

        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", QUARTIER.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quartierId").value(QUARTIER.toString()))
            .andExpect(jsonPath("$.quartierNom").value("Angré"))
            .andExpect(jsonPath("$.ville").value("Abidjan"))
            .andExpect(jsonPath("$.multiplicateur").value(1.50))
            .andExpect(jsonPath("$.palier").value(2))
            .andExpect(jsonPath("$.plafond").value(2.50))
            .andExpect(jsonPath("$.plafonne").value(false))
            .andExpect(jsonPath("$.ratio").value(6.50))
            .andExpect(jsonPath("$.demandesOuvertes").value(13))
            .andExpect(jsonPath("$.prestatairesDisponibles").value(2))
            .andExpect(jsonPath("$.fenetreDebut").value("2026-12-24T10:00:00.123456"))
            .andExpect(jsonPath("$.fenetreFin").value("2026-12-25T10:00:00.123456"))
            .andExpect(jsonPath("$.paliers", hasSize(3)))
            .andExpect(jsonPath("$.paliers[0].ratioSuperieurA").value(3))
            .andExpect(jsonPath("$.paliers[0].multiplicateur").value(1.25))
            .andExpect(jsonPath("$.paliers[1].ratioSuperieurA").value(5))
            .andExpect(jsonPath("$.paliers[1].multiplicateur").value(1.50))
            .andExpect(jsonPath("$.paliers[2].ratioSuperieurA").value(10))
            .andExpect(jsonPath("$.paliers[2].multiplicateur").value(2.00))
            // Montants décimaux au centième, jamais en notation scientifique (10 et non 1E+1).
            .andExpect(content().string(containsString("\"multiplicateur\":1.50,")))
            .andExpect(content().string(containsString("\"plafond\":2.50,")))
            .andExpect(content().string(containsString("\"ratioSuperieurA\":10,")));

        verify(computeSurgePricingUseCase).execute(QUARTIER);
    }

    @Test
    @WithMockUser(username = LECTEUR, roles = "PRESTATAIRE")
    @DisplayName("ouvert à tout compte connecté : un prestataire lit le surge de son quartier")
    void prestataire() throws Exception {
        when(computeSurgePricingUseCase.execute(QUARTIER)).thenReturn(SurgePricing.calculer(
            new TensionQuartier(QUARTIER, "Angré", "Abidjan", 0, 0), FIN.minusHours(24), FIN, GrilleSurge.REFERENCE));

        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", QUARTIER.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.multiplicateur").value(1.00))
            .andExpect(jsonPath("$.palier").value(0))
            .andExpect(jsonPath("$.ratio").value(0.00));
    }

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("quartier inconnu : 404")
    void quartierInconnu() throws Exception {
        when(computeSurgePricingUseCase.execute(QUARTIER)).thenThrow(new QuartierIntrouvableException(QUARTIER));

        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", QUARTIER.toString()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.message").value("Quartier introuvable"));
    }

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("quartier_id absent, vide, ou sous un autre nom (quartierId) : 400 qui nomme le paramètre, sans calcul")
    void quartierAbsent() throws Exception {
        mvc.perform(get("/api/v1/pricing/surge"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("Paramètre « quartier_id » manquant"));
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « quartier_id » manquant"));
        mvc.perform(get("/api/v1/pricing/surge").param("quartierId", QUARTIER.toString()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « quartier_id » manquant"));

        verifyNoInteractions(computeSurgePricingUseCase);
    }

    @Test
    @WithMockUser(username = LECTEUR)
    @DisplayName("quartier_id qui n'est pas un UUID : 400 qui nomme le paramètre, sans renvoyer la valeur reçue")
    void quartierMalForme() throws Exception {
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", "cocody<script>"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("Valeur invalide pour « quartier_id »"));

        verifyNoInteractions(computeSurgePricingUseCase);
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", QUARTIER.toString()))
            .andExpect(status().isForbidden());

        verifyNoInteractions(computeSurgePricingUseCase);
    }
}

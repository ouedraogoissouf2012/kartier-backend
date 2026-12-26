package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSequestreUseCase;
import com.kartier.application.port.in.LibererSequestreUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutReglement;
import com.kartier.domain.model.sequestre.StatutSequestre;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du séquestre (#5), avec la vraie configuration de sécurité : l'acteur vient toujours du jeton, les refus
 * du domaine deviennent 403, 404 ou 409, et la réponse n'expose jamais les références du prestataire de paiement.
 */
@WebMvcTest(controllers = SequestreController.class)
@Import(SecurityConfig.class)
class SequestreControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID USER = UUID.fromString(UTILISATEUR);
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID DEVIS = UUID.fromString("dededede-0000-0000-0000-000000000006");
    private static final UUID SEQUESTRE = UUID.fromString("5e5e5e5e-0000-0000-0000-000000000007");
    private static final LocalDateTime CREE_LE = LocalDateTime.of(2026, 12, 20, 10, 15, 30);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ConsulterSequestreUseCase consulterSequestreUseCase;

    @MockBean
    private LibererSequestreUseCase libererSequestreUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("GET : 200, séquestre détenu avec sa libération prévue ; l'utilisateur est celui du jeton ; aucune référence exposée")
    void consulter() throws Exception {
        when(consulterSequestreUseCase.execute(any())).thenReturn(new EtatSequestre(detenu(), EtatFondsLitige.LIBRE,
            CREE_LE.plusDays(9)));

        mvc.perform(get("/api/v1/demandes/{id}/sequestre", DEMANDE))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(SEQUESTRE.toString()))
            .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
            .andExpect(jsonPath("$.devisId").value(DEVIS.toString()))
            .andExpect(jsonPath("$.montantXof").value(25000))
            .andExpect(jsonPath("$.statut").value("HELD"))
            .andExpect(jsonPath("$.creeLe").value("2026-12-20T10:15:30"))
            .andExpect(jsonPath("$.encaisseLe").value("2026-12-21T10:15:30"))
            .andExpect(jsonPath("$.motifCloture").value(nullValue()))
            .andExpect(jsonPath("$.partPrestataireXof").value(nullValue()))
            .andExpect(jsonPath("$.reglement").value(nullValue()))
            .andExpect(jsonPath("$.etatLitige").value("LIBRE"))
            .andExpect(jsonPath("$.liberationAutomatiqueLe").value("2026-12-29T10:15:30"))
            .andExpect(jsonPath("$", not(hasKey("referenceEncaissement"))))
            .andExpect(jsonPath("$", not(hasKey("referenceReglement"))))
            .andExpect(jsonPath("$", not(hasKey("clientId"))));

        verify(consulterSequestreUseCase).execute(new ConsulterSequestreUseCase.Query(DEMANDE, USER));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("PUT liberer : 200 avec le séquestre libéré et son règlement à transmettre ; l'acteur est celui du jeton")
    void liberer() throws Exception {
        Sequestre libere = detenu().toBuilder()
            .statut(StatutSequestre.RELEASED)
            .motifCloture(MotifCloture.CONFIRMATION_CLIENT)
            .closLe(CREE_LE.plusDays(3))
            .repartition(new Repartition(25_000, 0))
            .reglement(StatutReglement.A_TRANSMETTRE)
            .build();
        when(libererSequestreUseCase.execute(any())).thenReturn(new EtatSequestre(libere, EtatFondsLitige.LIBRE, null));

        mvc.perform(put("/api/v1/demandes/{id}/sequestre/liberer", DEMANDE)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\": \"" + UUID.randomUUID() + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("RELEASED"))
            .andExpect(jsonPath("$.motifCloture").value("CONFIRMATION_CLIENT"))
            .andExpect(jsonPath("$.closLe").value("2026-12-23T10:15:30"))
            .andExpect(jsonPath("$.partPrestataireXof").value(25000))
            .andExpect(jsonPath("$.partClientXof").value(0))
            .andExpect(jsonPath("$.reglement").value("A_TRANSMETTRE"))
            .andExpect(jsonPath("$.reglementTransmisLe").value(nullValue()))
            .andExpect(jsonPath("$.liberationAutomatiqueLe").value(nullValue()));

        verify(libererSequestreUseCase).execute(new LibererSequestreUseCase.Command(DEMANDE, USER));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("refus du domaine : 403 accès, 404 sans séquestre, 409 état, chacun avec son message")
    void refus() throws Exception {
        doThrow(AccesSequestreRefuseException.demandeInaccessible()).when(consulterSequestreUseCase).execute(any());
        mvc.perform(get("/api/v1/demandes/{id}/sequestre", DEMANDE))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));

        doThrow(new SequestreIntrouvableException()).when(consulterSequestreUseCase).execute(any());
        mvc.perform(get("/api/v1/demandes/{id}/sequestre", DEMANDE))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404));

        doThrow(AccesSequestreRefuseException.reserveAuClient()).when(libererSequestreUseCase).execute(any());
        mvc.perform(put("/api/v1/demandes/{id}/sequestre/liberer", DEMANDE))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Seul le client de la demande peut libérer les fonds"));

        // doThrow : re-stubber par when(...) appellerait le mock, qui lève déjà l'exception précédente.
        doThrow(new ConflitSequestreException(Motif.LITIGE_EN_COURS, "Un litige est en cours sur cette demande"))
            .when(libererSequestreUseCase).execute(any());
        mvc.perform(put("/api/v1/demandes/{id}/sequestre/liberer", DEMANDE))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.message").value("Un litige est en cours sur cette demande"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("identifiant de demande mal formé : 400, use case jamais appelé")
    void identifiantMalForme() throws Exception {
        mvc.perform(get("/api/v1/demandes/{id}/sequestre", "pas-un-uuid")).andExpect(status().isBadRequest());

        verifyNoInteractions(consulterSequestreUseCase);
    }

    @Test
    @DisplayName("sans authentification : refusé partout, aucun use case n'est appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(get("/api/v1/demandes/{id}/sequestre", DEMANDE)).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/demandes/{id}/sequestre/liberer", DEMANDE)).andExpect(status().isForbidden());

        verifyNoInteractions(consulterSequestreUseCase, libererSequestreUseCase);
    }

    private static Sequestre detenu() {
        return Sequestre.builder()
            .id(SEQUESTRE)
            .demandeId(DEMANDE)
            .devisId(DEVIS)
            .clientId(USER)
            .prestataireId(UUID.randomUUID())
            .montantXof(25_000)
            .statut(StatutSequestre.HELD)
            .creeLe(CREE_LE)
            .referenceEncaissement("FLW-SECRET-1")
            .encaisseLe(CREE_LE.plusDays(1))
            .build();
    }
}

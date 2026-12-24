package com.kartier.web.controller;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase.Command;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.security.JwtAdapter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrat HTTP du changement de statut (#21), avec la vraie configuration de sécurité. */
@WebMvcTest(controllers = DemandeController.class)
@Import(SecurityConfig.class)
class DemandeControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private CreateDemandeUseCase createDemandeUseCase;

    @MockBean
    private GetDemandesClientUseCase getDemandesClientUseCase;

    @MockBean
    private GetDemandesRecuesUseCase getDemandesRecuesUseCase;

    @MockBean
    private UpdateDemandeStatutUseCase updateDemandeStatutUseCase;

    @MockBean
    private JwtAdapter jwtAdapter;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("l'acteur transmis au use case est l'utilisateur authentifié, avec la demande et le statut demandés")
    void acteurIssuDuJeton() throws Exception {
        when(updateDemandeStatutUseCase.execute(any())).thenReturn(demande(StatutDemande.EN_COURS));

        changerStatut("EN_COURS").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("EN_COURS"));

        ArgumentCaptor<Command> commande = ArgumentCaptor.forClass(Command.class);
        verify(updateDemandeStatutUseCase).execute(commande.capture());
        assertThat(commande.getValue()).isEqualTo(
            new Command(DEMANDE, UUID.fromString(UTILISATEUR), StatutDemande.EN_COURS));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("utilisateur étranger à la demande, ou transition interdite à son rôle : 403")
    void accesRefuseEn403() throws Exception {
        when(updateDemandeStatutUseCase.execute(any()))
            .thenThrow(new AccesDemandeRefuseException("Vous ne participez pas à cette demande"));

        changerStatut("TERMINEE")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.message").value("Vous ne participez pas à cette demande"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("transition inexistante : 409")
    void transitionInvalideEn409() throws Exception {
        when(updateDemandeStatutUseCase.execute(any()))
            .thenThrow(new TransitionStatutInvalideException(StatutDemande.TERMINEE, StatutDemande.OUVERTE));

        changerStatut("OUVERTE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        changerStatut("TERMINEE").andExpect(status().isForbidden());

        verifyNoInteractions(updateDemandeStatutUseCase);
    }

    private ResultActions changerStatut(String statut) throws Exception {
        return mvc.perform(put("/api/v1/demandes/{id}/statut", DEMANDE)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"statut\":\"" + statut + "\"}"));
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(UUID.randomUUID())
            .prestataireId(UUID.fromString(UTILISATEUR))
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite")
            .statut(statut)
            .build();
    }
}

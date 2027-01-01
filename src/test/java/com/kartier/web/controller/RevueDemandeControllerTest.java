package com.kartier.web.controller;

import com.kartier.application.port.in.GetRevueDemandeUseCase;
import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.application.port.in.SubmitEvaluationUseCase.Command;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.exception.EvaluationInvalideException;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutRevue;
import com.kartier.domain.model.VueRevue;
import com.kartier.infrastructure.security.AuthentificationParJeton;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrat HTTP de la revue en double aveugle (#7), avec la vraie configuration de sécurité. */
@WebMvcTest(controllers = RevueDemandeController.class)
@Import(SecurityConfig.class)
class RevueDemandeControllerTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final UUID AUTRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final LocalDateTime ECHEANCE = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final LocalDateTime SOUMISE = LocalDateTime.of(2026, 12, 21, 8, 0);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private SubmitEvaluationUseCase submitEvaluationUseCase;

    @MockBean
    private GetRevueDemandeUseCase getRevueDemandeUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("POST : l'évaluateur vient du jeton, la demande du chemin ; un évalué ou un évaluateur glissé dans le corps est ignoré")
    void identitesNonChoisiesParLeClient() throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenReturn(enAttente());

        noter("{\"note\":4,\"commentaire\":\"Bien\",\"evalueId\":\"" + TIERS + "\",\"evaluateurId\":\"" + TIERS + "\"}")
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", endsWith("/api/v1/demandes/" + DEMANDE + "/review")));

        ArgumentCaptor<Command> commande = ArgumentCaptor.forClass(Command.class);
        verify(submitEvaluationUseCase).execute(commande.capture());
        assertThat(commande.getValue()).isEqualTo(new Command(DEMANDE, UUID.fromString(UTILISATEUR), 4, "Bien"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("POST : la réponse montre la note donnée et aucune note reçue tant qu'elle n'est pas révélée")
    void reponseEnAttente() throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenReturn(enAttente());

        noter("{\"note\":4,\"commentaire\":\"Bien\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
            .andExpect(jsonPath("$.role").value("CLIENT"))
            .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
            .andExpect(jsonPath("$.echeance").value("2026-12-23T10:00:00"))
            .andExpect(jsonPath("$.noteDonnee.note").value(4))
            .andExpect(jsonPath("$.noteDonnee.commentaire").value("Bien"))
            .andExpect(jsonPath("$.noteDonnee.soumiseLe").value("2026-12-21T08:00:00"))
            .andExpect(jsonPath("$.noteDonnee.reveleeLe").value("2026-12-23T10:00:00"))
            .andExpect(jsonPath("$.noteRecue").value(nullValue()));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("GET : le lecteur vient du jeton ; la note reçue apparaît une fois révélée")
    void lectureRevelee() throws Exception {
        Evaluation recue = Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .evaluateurId(AUTRE)
            .evalueId(UUID.fromString(UTILISATEUR))
            .note(2)
            .commentaire("Absent au rendez-vous")
            .createdAt(SOUMISE.minusHours(5))
            .revealedAt(SOUMISE.plusHours(1))
            .build();
        when(getRevueDemandeUseCase.execute(new GetRevueDemandeUseCase.Query(DEMANDE, UUID.fromString(UTILISATEUR))))
            .thenReturn(new VueRevue(DEMANDE, ParticipantDemande.CLIENT, StatutRevue.REVELEE, ECHEANCE, noteDonnee(), recue));

        lire()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REVELEE"))
            .andExpect(jsonPath("$.noteRecue.note").value(2))
            .andExpect(jsonPath("$.noteRecue.commentaire").value("Absent au rendez-vous"))
            .andExpect(jsonPath("$.noteRecue.soumiseLe").value("2026-12-21T03:00:00"))
            .andExpect(jsonPath("$.noteRecue.reveleeLe").value("2026-12-21T09:00:00"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("GET : demande non terminée, non évaluable : ni échéance ni note")
    void lectureNonEvaluable() throws Exception {
        when(getRevueDemandeUseCase.execute(any()))
            .thenReturn(new VueRevue(DEMANDE, ParticipantDemande.PRESTATAIRE, StatutRevue.NON_EVALUABLE, null, null, null));

        lire()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("NON_EVALUABLE"))
            .andExpect(jsonPath("$.role").value("PRESTATAIRE"))
            .andExpect(jsonPath("$.echeance").value(nullValue()))
            .andExpect(jsonPath("$.noteDonnee").value(nullValue()))
            .andExpect(jsonPath("$.noteRecue").value(nullValue()));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "{\"note\":0}",
        "{\"note\":6}",
        "{}",
        "{\"note\":null}",
        "{\"note\":\"quatre\"}",
    })
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("POST : note absente, hors de 1 à 5 ou illisible : 400, le use case n'est pas appelé")
    void noteInvalide(String corps) throws Exception {
        noter(corps).andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(submitEvaluationUseCase);
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("POST : commentaire de plus de 500 caractères : 400, le use case n'est pas appelé")
    void commentaireTropLong() throws Exception {
        noter("{\"note\":3,\"commentaire\":\"" + "a".repeat(501) + "\"}").andExpect(status().isBadRequest());

        verifyNoInteractions(submitEvaluationUseCase);
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("étranger à la demande : 403")
    void intrus() throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenThrow(new AccesDemandeRefuseException("Vous ne participez pas à cette demande"));
        when(getRevueDemandeUseCase.execute(any())).thenThrow(new AccesDemandeRefuseException("Vous ne participez pas à cette demande"));

        noter("{\"note\":4}").andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        lire().andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Vous ne participez pas à cette demande"));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("demande introuvable : 404")
    void introuvable() throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenThrow(new DemandeIntrouvableException(DEMANDE));
        when(getRevueDemandeUseCase.execute(any())).thenThrow(new DemandeIntrouvableException(DEMANDE));

        noter("{\"note\":4}").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Demande introuvable"));
        lire().andExpect(status().isNotFound());
    }

    @ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.EnumSource(Motif.class)
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("conflit (non terminée, sans autre partie, déjà soumise, délai écoulé) : 409 et le motif en clair")
    void conflit(Motif motif) throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenThrow(new ConflitEvaluationException(motif));

        noter("{\"note\":4}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.message").value(motif.message()));
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("évaluation refusée par le domaine : 400")
    void invalideSelonLeDomaine() throws Exception {
        when(submitEvaluationUseCase.execute(any())).thenThrow(new EvaluationInvalideException("La note doit être comprise entre 1 et 5"));

        noter("{\"note\":4}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("La note doit être comprise entre 1 et 5"));
    }

    @Test
    @DisplayName("sans authentification : refusé, aucun use case n'est appelé")
    void nonAuthentifie() throws Exception {
        noter("{\"note\":4}").andExpect(status().isForbidden());
        lire().andExpect(status().isForbidden());

        verifyNoInteractions(submitEvaluationUseCase, getRevueDemandeUseCase);
    }

    private ResultActions noter(String corps) throws Exception {
        return mvc.perform(post("/api/v1/demandes/{id}/review", DEMANDE)
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private ResultActions lire() throws Exception {
        return mvc.perform(get("/api/v1/demandes/{id}/review", DEMANDE));
    }

    private static VueRevue enAttente() {
        return new VueRevue(DEMANDE, ParticipantDemande.CLIENT, StatutRevue.EN_ATTENTE, ECHEANCE, noteDonnee(), null);
    }

    private static Evaluation noteDonnee() {
        return Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .evaluateurId(UUID.fromString(UTILISATEUR))
            .evalueId(AUTRE)
            .note(4)
            .commentaire("Bien")
            .createdAt(SOUMISE)
            .revealedAt(ECHEANCE)
            .build();
    }
}

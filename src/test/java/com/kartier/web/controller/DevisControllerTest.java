package com.kartier.web.controller;

import com.kartier.application.port.in.AccepterDevisUseCase;
import com.kartier.application.port.in.GetDevisDemandeUseCase;
import com.kartier.application.port.in.ProposerDevisUseCase;
import com.kartier.application.port.in.RefuserDevisUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.DevisInvalideException;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.StatutDevis;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP des devis (#49), avec la vraie configuration de sécurité : l'acteur vient toujours du jeton,
 * jamais du corps ; le montant est validé (entier, borné) avant d'atteindre le use case ; les refus du
 * domaine deviennent 400, 403 ou 409.
 */
@WebMvcTest(controllers = DevisController.class)
@Import(SecurityConfig.class)
class DevisControllerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000005";
    private static final UUID USER = UUID.fromString(UTILISATEUR);
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID DEVIS = UUID.fromString("ffffffff-0000-0000-0000-000000000006");
    private static final UUID AUTRE = UUID.fromString("99999999-0000-0000-0000-000000000009");
    private static final LocalDateTime PROPOSE_LE = LocalDateTime.of(2026, 12, 24, 10, 15, 30);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProposerDevisUseCase proposerDevisUseCase;

    @MockBean
    private GetDevisDemandeUseCase getDevisDemandeUseCase;

    @MockBean
    private AccepterDevisUseCase accepterDevisUseCase;

    @MockBean
    private RefuserDevisUseCase refuserDevisUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("POST /api/v1/demandes/{id}/devis")
    class Proposer {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("201 avec le devis ; l'auteur est l'utilisateur du jeton, un identifiant glissé dans le corps est ignoré")
        void proposeAvecLActeurDuJeton() throws Exception {
            when(proposerDevisUseCase.execute(any())).thenReturn(devis(StatutDevis.PROPOSE));

            proposer("{\"montantXof\": 25000, \"description\": \"Remplacement du siphon\","
                + " \"prestataireId\": \"" + AUTRE + "\", \"userId\": \"" + AUTRE + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(DEVIS.toString()))
                .andExpect(jsonPath("$.demandeId").value(DEMANDE.toString()))
                .andExpect(jsonPath("$.prestataireId").value(UTILISATEUR))
                .andExpect(jsonPath("$.montantXof").value(25000))
                .andExpect(jsonPath("$.description").value("Remplacement du siphon"))
                .andExpect(jsonPath("$.statut").value("PROPOSE"))
                .andExpect(jsonPath("$.proposeLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.expireLe").value("2027-01-23T10:15:30"))
                .andExpect(jsonPath("$.clotureLe").value(nullValue()));

            verify(proposerDevisUseCase).execute(
                new ProposerDevisUseCase.Command(DEMANDE, USER, 25_000, "Remplacement du siphon"));
        }

        @ParameterizedTest(name = "montant {0}")
        @ValueSource(strings = {"25000.5", "25000.01", "0.5", "0", "-1", "-25000", "10000001", "1e400", "null", "\"vingt mille\""})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("montant décimal, nul, négatif, au-delà de la borne, absent ou non numérique : 400, use case jamais appelé")
        void montantInvalide(String montant) throws Exception {
            proposer("{\"montantXof\": " + montant + ", \"description\": \"Travaux\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

            verifyNoInteractions(proposerDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un montant décimal n'est jamais tronqué : le message dit qu'il faut un entier")
        void montantDecimalExplique() throws Exception {
            proposer("{\"montantXof\": 25000.5, \"description\": \"Travaux\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("entier")));
        }

        @ParameterizedTest(name = "montant {0}")
        @ValueSource(strings = {"1", "10000000", "10000000.0", "1e3"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("bornes incluses et notation exponentielle entière : acceptées")
        void montantsLimitesAcceptes(String montant) throws Exception {
            when(proposerDevisUseCase.execute(any())).thenReturn(devis(StatutDevis.PROPOSE));

            proposer("{\"montantXof\": " + montant + ", \"description\": \"Travaux\"}").andExpect(status().isCreated());
        }

        /** Un client Dart qui modélise le montant en {@code double} envoie {@code 25000.0} : c'est un entier. */
        @ParameterizedTest(name = "montant {0}")
        @ValueSource(strings = {"25000", "25000.0", "25000.000", "2.5E4", "2.5e+4"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une valeur entière est acceptée quelle que soit son écriture JSON, et transmise exactement")
        void montantEntierQuelleQueSoitSonEcriture(String montant) throws Exception {
            when(proposerDevisUseCase.execute(any())).thenReturn(devis(StatutDevis.PROPOSE));

            proposer("{\"montantXof\": " + montant + ", \"description\": \"Travaux\"}").andExpect(status().isCreated());

            verify(proposerDevisUseCase).execute(new ProposerDevisUseCase.Command(DEMANDE, USER, 25_000, "Travaux"));
        }

        @ParameterizedTest(name = "description {0}")
        @ValueSource(strings = {"\"\"", "\"   \"", "null"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("description absente ou vide : 400, use case jamais appelé")
        void descriptionVide(String description) throws Exception {
            proposer("{\"montantXof\": 25000, \"description\": " + description + "}")
                .andExpect(status().isBadRequest());

            verifyNoInteractions(proposerDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("description de plus de 1000 caractères : 400, use case jamais appelé")
        void descriptionTropLongue() throws Exception {
            proposer("{\"montantXof\": 25000, \"description\": \"" + "a".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest());

            verifyNoInteractions(proposerDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("corps illisible : 400")
        void corpsIllisible() throws Exception {
            proposer("{montantXof: ").andExpect(status().isBadRequest());

            verifyNoInteractions(proposerDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("refus d'accès du domaine (tiers, client) : 403 avec son message")
        void accesRefuse() throws Exception {
            when(proposerDevisUseCase.execute(any())).thenThrow(AccesDevisRefuseException.reserveAuPrestataire());

            proposer("{\"montantXof\": 25000, \"description\": \"Travaux\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Seul le prestataire de la demande peut proposer un devis"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("conflit d'état (devis déjà accepté, demande close) : 409 avec son message")
        void conflit() throws Exception {
            when(proposerDevisUseCase.execute(any())).thenThrow(ConflitDevisException.dejaAccepte());

            proposer("{\"montantXof\": 25000, \"description\": \"Travaux\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DEVIS_DEJA_ACCEPTE"))
                .andExpect(jsonPath("$.message").value("Un devis a déjà été accepté pour cette demande : il n'est plus modifiable"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("saisie refusée par le domaine : 400 avec son message")
        void saisieRefuseeParLeDomaine() throws Exception {
            when(proposerDevisUseCase.execute(any())).thenThrow(new DevisInvalideException("montant hors bornes"));

            proposer("{\"montantXof\": 25000, \"description\": \"Travaux\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("montant hors bornes"));
        }

        private ResultActions proposer(String corps) throws Exception {
            return mvc.perform(post("/api/v1/demandes/{id}/devis", DEMANDE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/demandes/{id}/devis")
    class Lister {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("200 avec l'historique dans l'ordre du use case ; le lecteur est l'utilisateur du jeton")
        void liste() throws Exception {
            Devis remplace = devis(StatutDevis.REMPLACE).toBuilder().id(AUTRE).clotureLe(PROPOSE_LE.plusHours(1)).build();
            when(getDevisDemandeUseCase.execute(any())).thenReturn(Tranche.derniere(List.of(devis(StatutDevis.PROPOSE), remplace)));

            mvc.perform(get("/api/v1/demandes/{id}/devis", DEMANDE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(DEVIS.toString()))
                .andExpect(jsonPath("$[0].statut").value("PROPOSE"))
                .andExpect(jsonPath("$[1].id").value(AUTRE.toString()))
                .andExpect(jsonPath("$[1].statut").value("REMPLACE"))
                .andExpect(jsonPath("$[1].clotureLe").value("2026-12-24T11:15:30"));

            verify(getDevisDemandeUseCase).execute(new GetDevisDemandeUseCase.Query(DEMANDE, USER, Pagination.premiere()));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("tiers : 403")
        void tiers() throws Exception {
            when(getDevisDemandeUseCase.execute(any())).thenThrow(AccesDevisRefuseException.demandeInaccessible());

            mvc.perform(get("/api/v1/demandes/{id}/devis", DEMANDE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        }
    }

    @Nested
    @DisplayName("PUT /api/v1/devis/{id}/accepter et /refuser")
    class Repondre {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("accepter : 200, c'est le use case d'acceptation qui est appelé, avec l'acteur du jeton")
        void accepter() throws Exception {
            when(accepterDevisUseCase.execute(any())).thenReturn(
                devis(StatutDevis.ACCEPTE).toBuilder().clotureLe(PROPOSE_LE.plusDays(1)).build());

            mvc.perform(put("/api/v1/devis/{id}/accepter", DEVIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTE"))
                .andExpect(jsonPath("$.clotureLe").value("2026-12-25T10:15:30"));

            verify(accepterDevisUseCase).execute(new AccepterDevisUseCase.Command(DEVIS, USER));
            verifyNoInteractions(refuserDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("refuser : 200, c'est le use case de refus qui est appelé, avec l'acteur du jeton")
        void refuser() throws Exception {
            when(refuserDevisUseCase.execute(any())).thenReturn(
                devis(StatutDevis.REFUSE).toBuilder().clotureLe(PROPOSE_LE.plusDays(1)).build());

            mvc.perform(put("/api/v1/devis/{id}/refuser", DEVIS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSE"));

            verify(refuserDevisUseCase).execute(new RefuserDevisUseCase.Command(DEVIS, USER));
            verifyNoInteractions(accepterDevisUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("accepter un devis inaccessible ou en étant le prestataire : 403")
        void accepterRefuse() throws Exception {
            when(accepterDevisUseCase.execute(any())).thenThrow(AccesDevisRefuseException.reserveAuClient());

            mvc.perform(put("/api/v1/devis/{id}/accepter", DEVIS))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Seul le client de la demande peut accepter ou refuser un devis"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("devis qui n'est plus en attente, ou expiré : 409")
        void conflits() throws Exception {
            when(accepterDevisUseCase.execute(any())).thenThrow(ConflitDevisException.expire("02/01/2027 à 10:00"));
            when(refuserDevisUseCase.execute(any())).thenThrow(ConflitDevisException.clos(StatutDevis.ACCEPTE, "refusé"));

            mvc.perform(put("/api/v1/devis/{id}/accepter", DEVIS))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEVIS_EXPIRE"))
                .andExpect(jsonPath("$.message").value("Ce devis a expiré le 02/01/2027 à 10:00 : demandez-en un nouveau au prestataire"));
            mvc.perform(put("/api/v1/devis/{id}/refuser", DEVIS))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEVIS_CLOS"))
                .andExpect(jsonPath("$.message").value("Ce devis a déjà été accepté : il ne peut plus être refusé"));
        }
    }

    @Test
    @DisplayName("sans authentification : refusé partout, aucun use case n'est appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(post("/api/v1/demandes/{id}/devis", DEMANDE)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantXof\": 25000, \"description\": \"Travaux\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/demandes/{id}/devis", DEMANDE)).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/devis/{id}/accepter", DEVIS)).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/devis/{id}/refuser", DEVIS)).andExpect(status().isForbidden());

        verifyNoInteractions(proposerDevisUseCase, getDevisDemandeUseCase, accepterDevisUseCase, refuserDevisUseCase);
    }

    private static Devis devis(StatutDevis statut) {
        return Devis.builder()
            .id(DEVIS)
            .demandeId(DEMANDE)
            .prestataireId(USER)
            .montantXof(25_000)
            .description("Remplacement du siphon")
            .statut(statut)
            .proposeLe(PROPOSE_LE)
            .expireLe(PROPOSE_LE.plusDays(30))
            .build();
    }
}

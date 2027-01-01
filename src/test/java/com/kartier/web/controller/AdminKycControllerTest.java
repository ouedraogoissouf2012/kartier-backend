package com.kartier.web.controller;

import com.kartier.application.fake.PiecesIdentite;
import com.kartier.application.port.in.ConsulterDocumentKycUseCase;
import com.kartier.application.port.in.DeciderKycUseCase;
import com.kartier.application.port.in.ListerDossiersKycUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DecisionKycInvalideException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du KYC côté administration (#8), avec la vraie configuration de sécurité : tout est réservé au rôle
 * ADMIN, y compris pour le prestataire concerné ; la pièce est renvoyée en flux, en pièce jointe, jamais sous forme
 * d'URL ; la clé de stockage n'apparaît dans aucune réponse.
 */
@WebMvcTest(controllers = AdminKycController.class)
@Import(SecurityConfig.class)
class AdminKycControllerTest {

    private static final String ADMINISTRATEUR = "aaaaaaaa-0000-0000-0000-00000000000a";
    private static final UUID ADMIN = UUID.fromString(ADMINISTRATEUR);
    private static final String UTILISATEUR_PRESTATAIRE = "bbbbbbbb-0000-0000-0000-000000000002";
    private static final UUID PRESTATAIRE = UUID.fromString(UTILISATEUR_PRESTATAIRE);
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime SOUMIS_LE = LocalDateTime.of(2026, 12, 24, 10, 15, 30);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private DeciderKycUseCase deciderKycUseCase;

    @MockBean
    private ConsulterDocumentKycUseCase consulterDocumentKycUseCase;

    @MockBean
    private ListerDossiersKycUseCase listerDossiersKycUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("PUT /api/v1/admin/users/{id}/kyc-status")
    class Decider {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("refus motivé : 200 ; le décideur est l'administrateur du jeton, le dossier celui du chemin")
        void refus() throws Exception {
            when(deciderKycUseCase.execute(any())).thenReturn(decide(StatutKyc.REJECTED, "Photo floue"));

            decider("{\"statut\": \"REJECTED\", \"motif\": \"Photo floue\", \"adminId\": \"" + PRESTATAIRE + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prestataireId").value(UTILISATEUR_PRESTATAIRE))
                .andExpect(jsonPath("$.statut").value("REJECTED"))
                .andExpect(jsonPath("$.typeDocument").value("PDF"))
                .andExpect(jsonPath("$.soumisLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.decideLe").value("2026-12-24T12:15:30"))
                .andExpect(jsonPath("$.decidePar").value(ADMINISTRATEUR))
                .andExpect(jsonPath("$.motifRefus").value("Photo floue"))
                .andExpect(jsonPath("$.cleDocument").doesNotExist());

            verify(deciderKycUseCase).execute(new DeciderKycUseCase.Command(ADMIN, PRESTATAIRE, StatutKyc.REJECTED, "Photo floue"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("validation sans motif : 200, motif transmis absent")
        void validation() throws Exception {
            when(deciderKycUseCase.execute(any())).thenReturn(decide(StatutKyc.APPROVED, null));

            decider("{\"statut\": \"APPROVED\"}").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("APPROVED"));

            verify(deciderKycUseCase).execute(new DeciderKycUseCase.Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null));
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"PRESTATAIRE", "CLIENT"})
        @DisplayName("un non-administrateur, même le prestataire concerné : 403, le use case n'est jamais appelé")
        void nonAdministrateur(String role) throws Exception {
            mvc.perform(put("/api/v1/admin/users/{id}/kyc-status", PRESTATAIRE)
                    .with(user(UTILISATEUR_PRESTATAIRE).roles(role))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"statut\": \"APPROVED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

            verifyNoInteractions(deciderKycUseCase);
        }

        @ParameterizedTest(name = "statut {0}")
        @ValueSource(strings = {"\"PENDING\"", "\"NOT_SUBMITTED\"", "\"approuvé\"", "null", "42"})
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("statut autre que APPROVED ou REJECTED, ou absent : 400, use case jamais appelé")
        void statutInvalide(String statut) throws Exception {
            decider("{\"statut\": " + statut + ", \"motif\": \"x\"}").andExpect(status().isBadRequest());

            verifyNoInteractions(deciderKycUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("statut inconnu : le message ne propose que les deux décisions possibles")
        void statutInconnuExplique() throws Exception {
            decider("{\"statut\": \"PENDING\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("APPROVED, REJECTED")));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("motif de plus de 400 caractères : 400, use case jamais appelé")
        void motifTropLong() throws Exception {
            decider("{\"statut\": \"REJECTED\", \"motif\": \"" + "m".repeat(401) + "\"}").andExpect(status().isBadRequest());

            verifyNoInteractions(deciderKycUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("refus sans motif (domaine) : 400 avec son message")
        void refusSansMotif() throws Exception {
            when(deciderKycUseCase.execute(any())).thenThrow(DecisionKycInvalideException.motifObligatoire());

            decider("{\"statut\": \"REJECTED\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le motif est obligatoire pour refuser une pièce d'identité"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("dossier déjà décidé : 409 ; aucun dossier : 404")
        void conflitEtAbsence() throws Exception {
            when(deciderKycUseCase.execute(any()))
                .thenThrow(ConflitKycException.dejaDecide(StatutKyc.APPROVED))
                .thenThrow(new DossierKycIntrouvableException());

            decider("{\"statut\": \"APPROVED\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOSSIER_KYC_DEJA_DECIDE"))
                .andExpect(jsonPath("$.message").value("Ce dossier est validé : seul un dossier en attente peut être validé ou refusé"));
            decider("{\"statut\": \"APPROVED\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Aucune pièce d'identité soumise par cet utilisateur"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("identifiant qui n'est pas un UUID : 400")
        void identifiantInvalide() throws Exception {
            mvc.perform(put("/api/v1/admin/users/{id}/kyc-status", "pas-un-uuid")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"statut\": \"APPROVED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

            verifyNoInteractions(deciderKycUseCase);
        }

        private ResultActions decider(String corps) throws Exception {
            return mvc.perform(put("/api/v1/admin/users/{id}/kyc-status", PRESTATAIRE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/users/{id}/kyc-document")
    class Document {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("200 : le flux exact, son type réel, en pièce jointe, jamais mis en cache ni interprété par le navigateur")
        void flux() throws Exception {
            byte[] contenu = PiecesIdentite.pdf();
            when(consulterDocumentKycUseCase.execute(any())).thenReturn(DocumentKyc.relu(contenu, TypeDocumentKyc.PDF));

            mvc.perform(get("/api/v1/admin/users/{id}/kyc-document", PRESTATAIRE))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(contenu))
                .andExpect(header().longValue("Content-Length", contenu.length))
                .andExpect(header().string("Content-Disposition",
                    "attachment; filename=\"kyc-" + UTILISATEUR_PRESTATAIRE + ".pdf\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"));

            verify(consulterDocumentKycUseCase).execute(new ConsulterDocumentKycUseCase.Query(ADMIN, PRESTATAIRE));
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"PRESTATAIRE", "CLIENT"})
        @DisplayName("un non-administrateur, même le prestataire concerné : 403, rien n'est lu")
        void nonAdministrateur(String role) throws Exception {
            mvc.perform(get("/api/v1/admin/users/{id}/kyc-document", PRESTATAIRE)
                    .with(user(UTILISATEUR_PRESTATAIRE).roles(role)))
                .andExpect(status().isForbidden());

            verifyNoInteractions(consulterDocumentKycUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("aucun dossier : 404 en JSON")
        void aucunDossier() throws Exception {
            when(consulterDocumentKycUseCase.execute(any())).thenThrow(new DossierKycIntrouvableException());

            mvc.perform(get("/api/v1/admin/users/{id}/kyc-document", PRESTATAIRE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/kyc")
    class Lister {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("sans filtre : la file des dossiers PENDING, dans l'ordre du use case, sans clé")
        void fileParDefaut() throws Exception {
            when(listerDossiersKycUseCase.execute(any())).thenReturn(Tranche.derniere(List.of(enAttente())));

            mvc.perform(get("/api/v1/admin/kyc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].prestataireId").value(UTILISATEUR_PRESTATAIRE))
                .andExpect(jsonPath("$[0].statut").value("PENDING"))
                .andExpect(jsonPath("$[0].cleDocument").doesNotExist());

            verify(listerDossiersKycUseCase).execute(new ListerDossiersKycUseCase.Query(ADMIN, StatutKyc.PENDING,
                Pagination.premiere()));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("filtre REJECTED : transmis au use case")
        void filtre() throws Exception {
            when(listerDossiersKycUseCase.execute(any())).thenReturn(Tranche.derniere(List.of()));

            mvc.perform(get("/api/v1/admin/kyc").param("statut", "REJECTED")).andExpect(status().isOk());

            verify(listerDossiersKycUseCase).execute(new ListerDossiersKycUseCase.Query(ADMIN, StatutKyc.REJECTED,
                Pagination.premiere()));
        }

        @ParameterizedTest(name = "statut {0}")
        @ValueSource(strings = {"NOT_SUBMITTED", "inconnu"})
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("filtre qui n'est pas un statut de dossier enregistré : 400")
        void filtreInvalide(String statut) throws Exception {
            mvc.perform(get("/api/v1/admin/kyc").param("statut", statut)).andExpect(status().isBadRequest());

            verifyNoInteractions(listerDossiersKycUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("un prestataire : 403")
        void nonAdministrateur() throws Exception {
            mvc.perform(get("/api/v1/admin/kyc")).andExpect(status().isForbidden());

            verifyNoInteractions(listerDossiersKycUseCase);
        }
    }

    @Test
    @DisplayName("sans authentification : refusé partout, aucun use case n'est appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(put("/api/v1/admin/users/{id}/kyc-status", PRESTATAIRE)
            .contentType(MediaType.APPLICATION_JSON).content("{\"statut\": \"APPROVED\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/users/{id}/kyc-document", PRESTATAIRE)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/kyc")).andExpect(status().isForbidden());

        verifyNoInteractions(deciderKycUseCase, consulterDocumentKycUseCase, listerDossiersKycUseCase);
    }

    private static DossierKyc enAttente() {
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.PENDING)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PDF)
            .soumisLe(SOUMIS_LE)
            .build();
    }

    private static DossierKyc decide(StatutKyc statut, String motif) {
        return enAttente().toBuilder()
            .statut(statut)
            .decideLe(SOUMIS_LE.plusHours(2))
            .decidePar(ADMIN)
            .motifRefus(motif)
            .build();
    }
}

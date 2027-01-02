package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterCertificationUseCase;
import com.kartier.application.port.in.DeciderCertificationUseCase;
import com.kartier.application.port.in.ListerCertificationsUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.CertificationIntrouvableException;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.exception.DecisionCertificationInvalideException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DossierCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du badge côté administration (#38), avec la vraie configuration de sécurité : tout est réservé au rôle
 * ADMIN, y compris pour le prestataire concerné ; l'auteur d'une action est toujours l'administrateur du jeton, jamais
 * un identifiant du corps de la requête.
 */
@WebMvcTest(controllers = AdminCertificationController.class)
@Import(SecurityConfig.class)
class AdminCertificationControllerTest {

    private static final String ADMINISTRATEUR = "aaaaaaaa-0000-0000-0000-00000000000a";
    private static final UUID ADMIN = UUID.fromString(ADMINISTRATEUR);
    private static final String UTILISATEUR_PRESTATAIRE = "bbbbbbbb-0000-0000-0000-000000000002";
    private static final UUID PRESTATAIRE = UUID.fromString(UTILISATEUR_PRESTATAIRE);
    private static final LocalDateTime DEMANDEE_LE = LocalDateTime.of(2026, 12, 24, 10, 15, 30);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ListerCertificationsUseCase listerCertificationsUseCase;

    @MockBean
    private ConsulterCertificationUseCase consulterCertificationUseCase;

    @MockBean
    private DeciderCertificationUseCase deciderCertificationUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    private static Certification dossier(StatutCertification statut, String motif) {
        Certification.Builder dossier = Certification.builder().prestataireId(PRESTATAIRE).statut(statut)
            .demandeeLe(DEMANDEE_LE);
        if (statut == StatutCertification.EN_REVUE) {
            dossier.priseEnRevueLe(DEMANDEE_LE.plusHours(1)).priseEnRevuePar(ADMIN);
        }
        if (statut.estUneDecision()) {
            dossier.decideeLe(DEMANDEE_LE.plusHours(2)).decideePar(ADMIN).motifRefus(motif);
        }
        return dossier.build();
    }

    @Nested
    @DisplayName("PUT /api/v1/admin/users/{id}/certification")
    class Decider {

        private ResultActions decider(String corps) throws Exception {
            return mvc.perform(put("/api/v1/admin/users/{id}/certification", PRESTATAIRE)
                .contentType(MediaType.APPLICATION_JSON).content(corps));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("certification : 200, badge porte, auteur pris sur le jeton et non sur le corps")
        void certification() throws Exception {
            when(deciderCertificationUseCase.execute(any())).thenReturn(dossier(StatutCertification.CERTIFIEE, null));

            decider("{\"statut\": \"CERTIFIEE\", \"adminId\": \"" + PRESTATAIRE + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prestataireId").value(UTILISATEUR_PRESTATAIRE))
                .andExpect(jsonPath("$.statut").value("CERTIFIEE"))
                .andExpect(jsonPath("$.certifie").value(true))
                .andExpect(jsonPath("$.demandeeLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.decideePar").value(ADMINISTRATEUR))
                .andExpect(jsonPath("$.motifRefus").doesNotExist());

            verify(deciderCertificationUseCase).execute(new DeciderCertificationUseCase.Command(
                ADMIN, PRESTATAIRE, StatutCertification.CERTIFIEE, null));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("refus motive : 200, motif rendu, badge non porte")
        void refus() throws Exception {
            when(deciderCertificationUseCase.execute(any()))
                .thenReturn(dossier(StatutCertification.REFUSEE, "Justificatifs incomplets"));

            decider("{\"statut\": \"REFUSEE\", \"motif\": \"Justificatifs incomplets\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSEE"))
                .andExpect(jsonPath("$.certifie").value(false))
                .andExpect(jsonPath("$.motifRefus").value("Justificatifs incomplets"));

            verify(deciderCertificationUseCase).execute(new DeciderCertificationUseCase.Command(
                ADMIN, PRESTATAIRE, StatutCertification.REFUSEE, "Justificatifs incomplets"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("prise en revue : 200, auteur et date de la revue rendus")
        void priseEnRevue() throws Exception {
            when(deciderCertificationUseCase.execute(any())).thenReturn(dossier(StatutCertification.EN_REVUE, null));

            decider("{\"statut\": \"EN_REVUE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_REVUE"))
                .andExpect(jsonPath("$.priseEnRevuePar").value(ADMINISTRATEUR))
                .andExpect(jsonPath("$.priseEnRevueLe").value("2026-12-24T11:15:30"));

            verify(deciderCertificationUseCase).execute(new DeciderCertificationUseCase.Command(
                ADMIN, PRESTATAIRE, StatutCertification.EN_REVUE, null));
        }

        @ParameterizedTest(name = "statut {0}")
        @ValueSource(strings = {"\"DEMANDEE\"", "\"NON_DEMANDEE\"", "\"certifie\"", "null", "42"})
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("action autre que EN_REVUE, CERTIFIEE ou REFUSEE, ou absente : 400, use case jamais appele")
        void actionInvalide(String statut) throws Exception {
            decider("{\"statut\": " + statut + "}").andExpect(status().isBadRequest());

            verifyNoInteractions(deciderCertificationUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("motif plus long que la limite : 400 avant tout appel au use case")
        void motifTropLong() throws Exception {
            decider("{\"statut\": \"REFUSEE\", \"motif\": \"" + "x".repeat(Certification.MOTIF_LONGUEUR_MAX + 1) + "\"}")
                .andExpect(status().isBadRequest());

            verifyNoInteractions(deciderCertificationUseCase);
        }

        /**
         * Chaque famille de refus a son statut. Les exceptions sont posées avec {@code doThrow} et non
         * {@code when(...).thenThrow(...)} : cette seconde forme appelle réellement {@code execute} pour enregistrer
         * le stub, et ferait donc lever le stub précédent au milieu du test.
         */
        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("saisie refusee par le domaine : 400, avec son code")
        void saisieRefuseeParLeDomaine() throws Exception {
            doThrow(DecisionCertificationInvalideException.motifObligatoire())
                .when(deciderCertificationUseCase).execute(any());

            decider("{\"statut\": \"REFUSEE\", \"motif\": \"x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DECISION_CERTIFICATION_INVALIDE"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("transition impossible : 409, avec son code")
        void transitionImpossible() throws Exception {
            doThrow(ConflitCertificationException.transitionImpossible(StatutCertification.CERTIFIEE,
                StatutCertification.REFUSEE)).when(deciderCertificationUseCase).execute(any());

            decider("{\"statut\": \"REFUSEE\", \"motif\": \"x\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSITION_CERTIFICATION_IMPOSSIBLE"));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("dossier absent : 404, avec son code")
        void dossierAbsent() throws Exception {
            doThrow(new CertificationIntrouvableException()).when(deciderCertificationUseCase).execute(any());

            decider("{\"statut\": \"CERTIFIEE\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CERTIFICATION_INTROUVABLE"));
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"PRESTATAIRE", "CLIENT"})
        @DisplayName("un non-administrateur, meme le prestataire concerne : 403, use case jamais appele")
        void nonAdministrateur(String role) throws Exception {
            mvc.perform(put("/api/v1/admin/users/{id}/certification", PRESTATAIRE)
                    .with(user(UTILISATEUR_PRESTATAIRE).roles(role))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"statut\": \"CERTIFIEE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

            verifyNoInteractions(deciderCertificationUseCase);
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/certifications")
    class Lister {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("sans parametre : file des demandes, premiere page par defaut")
        void fileParDefaut() throws Exception {
            when(listerCertificationsUseCase.execute(any()))
                .thenReturn(Tranche.derniere(List.of(dossier(StatutCertification.DEMANDEE, null))));

            mvc.perform(get("/api/v1/admin/certifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].statut").value("DEMANDEE"))
                .andExpect(jsonPath("$[0].certifie").value(false))
                .andExpect(header().doesNotExist("X-Curseur-Suivant"));

            verify(listerCertificationsUseCase).execute(new ListerCertificationsUseCase.Query(
                ADMIN, StatutCertification.DEMANDEE, Pagination.premiere()));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("statut et taille demandes : transmis tels quels au use case")
        void statutEtTaille() throws Exception {
            when(listerCertificationsUseCase.execute(any())).thenReturn(Tranche.derniere(List.of()));

            mvc.perform(get("/api/v1/admin/certifications").param("statut", "EN_REVUE").param("taille", "5"))
                .andExpect(status().isOk());

            verify(listerCertificationsUseCase).execute(new ListerCertificationsUseCase.Query(
                ADMIN, StatutCertification.EN_REVUE, new Pagination(5, null)));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("NON_DEMANDEE n'est pas un filtre accepte : 400 sans appeler le use case")
        void filtreInvalide() throws Exception {
            mvc.perform(get("/api/v1/admin/certifications").param("statut", "NON_DEMANDEE"))
                .andExpect(status().isBadRequest());

            verifyNoInteractions(listerCertificationsUseCase);
        }

        @Test
        @DisplayName("un prestataire ne lit pas la file : 403")
        void nonAdministrateur() throws Exception {
            mvc.perform(get("/api/v1/admin/certifications").with(user(UTILISATEUR_PRESTATAIRE).roles("PRESTATAIRE")))
                .andExpect(status().isForbidden());

            verifyNoInteractions(listerCertificationsUseCase);
        }
    }

    @Nested
    @DisplayName("GET /api/v1/admin/users/{id}/certification")
    class Consulter {

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("le dossier et son historique, de la plus ancienne action a la plus recente")
        void dossierEtHistorique() throws Exception {
            Certification demandee = dossier(StatutCertification.DEMANDEE, null);
            Certification refusee = demandee.appliquerDecisionAdmin(StatutCertification.REFUSEE, ADMIN,
                "Justificatifs incomplets", DEMANDEE_LE.plusHours(2));
            when(consulterCertificationUseCase.execute(any())).thenReturn(new DossierCertification(refusee,
                List.of(demandee.evenementCourant(), refusee.evenementCourant())));

            mvc.perform(get("/api/v1/admin/users/{id}/certification", PRESTATAIRE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certification.statut").value("REFUSEE"))
                .andExpect(jsonPath("$.historique.length()").value(2))
                .andExpect(jsonPath("$.historique[0].statut").value("DEMANDEE"))
                .andExpect(jsonPath("$.historique[0].auteurId").value(UTILISATEUR_PRESTATAIRE))
                .andExpect(jsonPath("$.historique[0].motif").doesNotExist())
                .andExpect(jsonPath("$.historique[1].statut").value("REFUSEE"))
                .andExpect(jsonPath("$.historique[1].auteurId").value(ADMINISTRATEUR))
                .andExpect(jsonPath("$.historique[1].motif").value("Justificatifs incomplets"));

            verify(consulterCertificationUseCase).execute(
                new ConsulterCertificationUseCase.Query(ADMIN, PRESTATAIRE));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("prestataire sans dossier : 404")
        void dossierIntrouvable() throws Exception {
            when(consulterCertificationUseCase.execute(any())).thenThrow(new CertificationIntrouvableException());

            mvc.perform(get("/api/v1/admin/users/{id}/certification", PRESTATAIRE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        @DisplayName("le prestataire concerne ne consulte pas son propre dossier d'administration : 403")
        void nonAdministrateur() throws Exception {
            mvc.perform(get("/api/v1/admin/users/{id}/certification", PRESTATAIRE)
                    .with(user(UTILISATEUR_PRESTATAIRE).roles("PRESTATAIRE")))
                .andExpect(status().isForbidden());

            verifyNoInteractions(consulterCertificationUseCase);
        }
    }
}

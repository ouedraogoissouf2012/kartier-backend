package com.kartier.web.controller;

import com.kartier.application.port.in.DemanderCertificationUseCase;
import com.kartier.application.port.in.GetCertificationUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.CritereCertification;
import com.kartier.domain.model.certification.DonneesEligibilite;
import com.kartier.domain.model.certification.Eligibilite;
import com.kartier.domain.model.certification.SituationCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du badge côté prestataire (#38), avec la vraie configuration de sécurité : réservé au rôle
 * PRESTATAIRE, et l'identité vient toujours du jeton — aucune route ne porte d'identifiant de prestataire, donc
 * personne ne peut demander le badge pour un autre.
 */
@WebMvcTest(controllers = CertificationController.class)
@Import(SecurityConfig.class)
class CertificationControllerTest {

    private static final String UTILISATEUR_PRESTATAIRE = "bbbbbbbb-0000-0000-0000-000000000002";
    private static final UUID PRESTATAIRE = UUID.fromString(UTILISATEUR_PRESTATAIRE);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetCertificationUseCase getCertificationUseCase;

    @MockBean
    private DemanderCertificationUseCase demanderCertificationUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    private static Eligibilite eligibilite(boolean kycValide, long evaluations) {
        return Eligibilite.evaluer(DonneesEligibilite.de(kycValide ? StatutKyc.APPROVED : StatutKyc.NOT_SUBMITTED,
            MAINTENANT.minusDays(200), new StatistiquesEvaluations(evaluations, evaluations * 5)), MAINTENANT);
    }

    @Nested
    @DisplayName("GET /api/v1/prestataires/certification")
    class Situation {

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("tous les criteres rendus avec leur libelle et leur etat, et la demande ouverte")
        void situationComplete() throws Exception {
            when(getCertificationUseCase.execute(any())).thenReturn(new SituationCertification(
                Certification.nonDemandee(PRESTATAIRE), eligibilite(true, 12)));

            mvc.perform(get("/api/v1/prestataires/certification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certification.statut").value("NON_DEMANDEE"))
                .andExpect(jsonPath("$.certification.certifie").value(false))
                .andExpect(jsonPath("$.peutDemander").value(true))
                .andExpect(jsonPath("$.prochaineDemandePossibleLe").doesNotExist())
                .andExpect(jsonPath("$.criteres.length()").value(CritereCertification.values().length))
                .andExpect(jsonPath("$.criteres[?(@.critere == 'KYC_VALIDE')].rempli").value(true))
                .andExpect(jsonPath("$.criteres[?(@.critere == 'ANCIENNETE')].libelle")
                    .value(hasItem(containsString(String.valueOf(CritereCertification.ANCIENNETE_MINIMALE.toDays())))));

            verify(getCertificationUseCase).execute(PRESTATAIRE);
        }

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("un critere manquant : rempli faux pour lui, et la demande fermee")
        void critereManquant() throws Exception {
            when(getCertificationUseCase.execute(any())).thenReturn(new SituationCertification(
                Certification.nonDemandee(PRESTATAIRE), eligibilite(false, 12)));

            mvc.perform(get("/api/v1/prestataires/certification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.peutDemander").value(false))
                .andExpect(jsonPath("$.criteres[?(@.critere == 'KYC_VALIDE')].rempli").value(false))
                .andExpect(jsonPath("$.criteres[?(@.critere == 'EVALUATIONS')].rempli").value(true));
        }

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("apres un refus, la date de la prochaine demande possible est rendue")
        void prochaineDemandePossible() throws Exception {
            LocalDateTime refusLe = MAINTENANT.minusDays(5);
            Certification refusee = Certification.builder().prestataireId(PRESTATAIRE)
                .statut(StatutCertification.REFUSEE).demandeeLe(MAINTENANT.minusDays(10))
                .decideeLe(refusLe).decideePar(UUID.randomUUID()).motifRefus("Justificatifs incomplets").build();
            when(getCertificationUseCase.execute(any()))
                .thenReturn(new SituationCertification(refusee, eligibilite(true, 12)));

            mvc.perform(get("/api/v1/prestataires/certification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certification.motifRefus").value("Justificatifs incomplets"))
                .andExpect(jsonPath("$.peutDemander").value(false))
                // Le JSON porte toujours les secondes ; LocalDateTime.toString() les omet quand elles sont nulles.
                .andExpect(jsonPath("$.prochaineDemandePossibleLe").value("2027-01-27T10:00:00"));
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"CLIENT", "ADMIN"})
        @DisplayName("un compte qui n'est pas prestataire : 403, use case jamais appele")
        void reserveAuxPrestataires(String role) throws Exception {
            mvc.perform(get("/api/v1/prestataires/certification").with(user(UTILISATEUR_PRESTATAIRE).roles(role)))
                .andExpect(status().isForbidden());

            verifyNoInteractions(getCertificationUseCase);
        }

        /**
         * Une requête anonyme est refusée exactement comme un rôle insuffisant : l'API ne distingue pas « pas de
         * jeton » de « mauvais rôle » sur cette route, et n'apprend donc rien à un appelant non authentifié.
         */
        @Test
        @DisplayName("sans jeton : 403 comme un role insuffisant, use case jamais appele")
        void sansJeton() throws Exception {
            mvc.perform(get("/api/v1/prestataires/certification")).andExpect(status().isForbidden());

            verifyNoInteractions(getCertificationUseCase);
        }
    }

    @Nested
    @DisplayName("POST /api/v1/prestataires/certification")
    class Demander {

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("demande deposee : 200, dossier DEMANDEE, identite prise sur le jeton")
        void demandeDeposee() throws Exception {
            when(demanderCertificationUseCase.execute(any())).thenReturn(Certification.builder()
                .prestataireId(PRESTATAIRE).statut(StatutCertification.DEMANDEE).demandeeLe(MAINTENANT).build());

            mvc.perform(post("/api/v1/prestataires/certification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("DEMANDEE"))
                .andExpect(jsonPath("$.prestataireId").value(UTILISATEUR_PRESTATAIRE))
                .andExpect(jsonPath("$.certifie").value(false));

            verify(demanderCertificationUseCase).execute(PRESTATAIRE);
        }

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("criteres non remplis : 409, et le corps enumere ce qui manque")
        void criteresNonRemplis() throws Exception {
            when(demanderCertificationUseCase.execute(any())).thenThrow(
                ConflitCertificationException.criteresNonRemplis(
                    java.util.EnumSet.of(CritereCertification.KYC_VALIDE)));

            mvc.perform(post("/api/v1/prestataires/certification"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("CRITERES_CERTIFICATION_NON_REMPLIS"))
                .andExpect(jsonPath("$.message").value(containsString(CritereCertification.KYC_VALIDE.libelle())));
        }

        @Test
        @WithMockUser(username = UTILISATEUR_PRESTATAIRE, roles = "PRESTATAIRE")
        @DisplayName("badge deja acquis : 409 avec son propre code")
        void dejaCertifie() throws Exception {
            when(demanderCertificationUseCase.execute(any())).thenThrow(ConflitCertificationException.dejaCertifie());

            mvc.perform(post("/api/v1/prestataires/certification"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEJA_CERTIFIE"));
        }

        @ParameterizedTest(name = "rôle {0}")
        @ValueSource(strings = {"CLIENT", "ADMIN"})
        @DisplayName("un compte qui n'est pas prestataire : 403, use case jamais appele")
        void reserveAuxPrestataires(String role) throws Exception {
            mvc.perform(post("/api/v1/prestataires/certification").with(user(UTILISATEUR_PRESTATAIRE).roles(role)))
                .andExpect(status().isForbidden());

            verifyNoInteractions(demanderCertificationUseCase);
        }
    }
}

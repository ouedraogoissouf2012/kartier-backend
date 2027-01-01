package com.kartier.web.controller;

import com.kartier.application.fake.PiecesIdentite;
import com.kartier.application.port.in.GetStatutKycUseCase;
import com.kartier.application.port.in.SoumettreKycUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP du KYC côté prestataire (#8), avec la vraie configuration de sécurité : seul un PRESTATAIRE soumet
 * et lit son statut ; l'identité vient du jeton ; le use case ne reçoit que les octets du fichier (ni son nom, ni
 * le type annoncé) ; la clé de stockage n'apparaît jamais dans une réponse.
 */
@WebMvcTest(controllers = KycController.class)
@Import(SecurityConfig.class)
class KycControllerTest {

    private static final String UTILISATEUR = "bbbbbbbb-0000-0000-0000-000000000002";
    private static final UUID PRESTATAIRE = UUID.fromString(UTILISATEUR);
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime SOUMIS_LE = LocalDateTime.of(2026, 12, 24, 10, 15, 30);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private SoumettreKycUseCase soumettreKycUseCase;

    @MockBean
    private GetStatutKycUseCase getStatutKycUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Nested
    @DisplayName("POST /api/v1/prestataires/kyc/submit")
    class Soumettre {

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("200 PENDING ; le use case reçoit l'utilisateur du jeton et les octets exacts, rien du nom ni du type annoncés")
        void soumission() throws Exception {
            byte[] contenu = PiecesIdentite.png();
            when(soumettreKycUseCase.execute(any())).thenReturn(enAttente());

            soumettre(new MockMultipartFile("document", "../../etc/passwd.jpg", "image/jpeg", contenu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("PENDING"))
                .andExpect(jsonPath("$.typeDocument").value("PNG"))
                .andExpect(jsonPath("$.soumisLe").value("2026-12-24T10:15:30"))
                .andExpect(jsonPath("$.decideLe").value(nullValue()))
                .andExpect(jsonPath("$.motifRefus").value(nullValue()))
                .andExpect(jsonPath("$.cleDocument").doesNotExist())
                .andExpect(jsonPath("$.decidePar").doesNotExist());

            ArgumentCaptor<SoumettreKycUseCase.Command> commande = ArgumentCaptor.forClass(SoumettreKycUseCase.Command.class);
            verify(soumettreKycUseCase).execute(commande.capture());
            assertThat(commande.getValue().prestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(commande.getValue().contenu()).isEqualTo(contenu);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("un CLIENT : 403, le use case n'est jamais appelé")
        void clientRefuse() throws Exception {
            soumettre(document()).andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));

            verifyNoInteractions(soumettreKycUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "ADMIN")
        @DisplayName("un ADMIN : 403, le use case n'est jamais appelé")
        void adminRefuse() throws Exception {
            soumettre(document()).andExpect(status().isForbidden());

            verifyNoInteractions(soumettreKycUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("partie « document » absente : 400, le use case n'est jamais appelé")
        void partieAbsente() throws Exception {
            soumettre(new MockMultipartFile("fichier", "cni.png", "image/png", PiecesIdentite.png()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Partie « document » manquante dans le formulaire multipart"));

            verifyNoInteractions(soumettreKycUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("requête qui n'est pas multipart : 415, le use case n'est jamais appelé")
        void pasMultipart() throws Exception {
            mvc.perform(post("/api/v1/prestataires/kyc/submit").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));

            verifyNoInteractions(soumettreKycUseCase);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("pièce refusée par le domaine (vide, exécutable) : 400 avec son message")
        void pieceInvalide() throws Exception {
            when(soumettreKycUseCase.execute(any())).thenThrow(DocumentKycInvalideException.formatNonAccepte());

            soumettre(document())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                    .value("Format non accepté : la pièce d'identité doit être une image JPEG ou PNG, ou un PDF"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("pièce trop volumineuse selon le domaine : 413")
        void pieceTropVolumineuse() throws Exception {
            when(soumettreKycUseCase.execute(any())).thenThrow(new DocumentKycTropVolumineuxException());

            soumettre(document())
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.message").value("Le document dépasse la taille maximale de 5 Mo"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("requête au-delà de la limite multipart du conteneur : 413 avec le même message")
        void limiteMultipart() throws Exception {
            when(soumettreKycUseCase.execute(any())).thenThrow(new MaxUploadSizeExceededException(5L * 1024 * 1024));

            soumettre(document())
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("Le document dépasse la taille maximale de 5 Mo"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("dossier en cours d'examen ou déjà validé : 409 avec son message")
        void conflit() throws Exception {
            when(soumettreKycUseCase.execute(any())).thenThrow(ConflitKycException.examenEnCours());

            soumettre(document()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_EN_COURS_D_EXAMEN"))
                .andExpect(jsonPath("$.message").value(
                    "Votre pièce d'identité est en cours d'examen : attendez la décision avant d'en soumettre une autre"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("refus d'accès du domaine (compte désactivé) : 403")
        void accesRefuseParLeDomaine() throws Exception {
            when(soumettreKycUseCase.execute(any())).thenThrow(AccesKycRefuseException.compteDesactive());

            soumettre(document()).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Compte désactivé"));
        }

        private ResultActions soumettre(MockMultipartFile fichier) throws Exception {
            return mvc.perform(multipart("/api/v1/prestataires/kyc/submit").file(fichier));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/prestataires/kyc")
    class Statut {

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("rien soumis : NOT_SUBMITTED, les autres champs vides ; lu pour l'utilisateur du jeton")
        void rienSoumis() throws Exception {
            when(getStatutKycUseCase.execute(PRESTATAIRE)).thenReturn(DossierKyc.nonSoumis(PRESTATAIRE));

            mvc.perform(get("/api/v1/prestataires/kyc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("NOT_SUBMITTED"))
                .andExpect(jsonPath("$.typeDocument").value(nullValue()))
                .andExpect(jsonPath("$.soumisLe").value(nullValue()));

            verify(getStatutKycUseCase).execute(PRESTATAIRE);
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "PRESTATAIRE")
        @DisplayName("refusé : le motif est renvoyé, ni la clé ni l'administrateur ne le sont")
        void refuse() throws Exception {
            when(getStatutKycUseCase.execute(PRESTATAIRE)).thenReturn(enAttente().toBuilder()
                .statut(StatutKyc.REJECTED)
                .decideLe(SOUMIS_LE.plusHours(3))
                .decidePar(UUID.randomUUID())
                .motifRefus("Photo floue")
                .build());

            mvc.perform(get("/api/v1/prestataires/kyc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REJECTED"))
                .andExpect(jsonPath("$.motifRefus").value("Photo floue"))
                .andExpect(jsonPath("$.decideLe").value("2026-12-24T13:15:30"))
                .andExpect(jsonPath("$.cleDocument").doesNotExist())
                .andExpect(jsonPath("$.decidePar").doesNotExist());
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("un CLIENT : 403")
        void clientRefuse() throws Exception {
            mvc.perform(get("/api/v1/prestataires/kyc")).andExpect(status().isForbidden());

            verifyNoInteractions(getStatutKycUseCase);
        }
    }

    @Test
    @DisplayName("sans authentification : refusé partout, aucun use case n'est appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(multipart("/api/v1/prestataires/kyc/submit").file(document())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/prestataires/kyc")).andExpect(status().isForbidden());

        verifyNoInteractions(soumettreKycUseCase, getStatutKycUseCase);
    }

    private static MockMultipartFile document() {
        return new MockMultipartFile("document", "cni.png", "image/png", PiecesIdentite.png());
    }

    private static DossierKyc enAttente() {
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.PENDING)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PNG)
            .soumisLe(SOUMIS_LE)
            .build();
    }
}

package com.kartier.web.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.AccesUtilisateurRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.DecisionKycInvalideException;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.exception.DevisInvalideException;
import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.exception.EvaluationInvalideException;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.exception.MessageVocalIntrouvableException;
import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.exception.PeriodeHeatmapInvalideException;
import com.kartier.domain.exception.PeriodeStatistiquesInvalideException;
import com.kartier.domain.exception.PlageCohortesInvalideException;
import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.exception.QuartierInconnuException;
import com.kartier.domain.exception.QuartierIntrouvableException;
import com.kartier.domain.exception.RayonRechercheInvalideException;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.exception.UserAlreadyExistsException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Traduction centrale des erreurs (#28), avec la vraie configuration de sécurité et les vrais filtres (identifiant de
 * corrélation, limite des messages vocaux). Un contrôleur de test lève chaque exception, ou reçoit des requêtes mal
 * formées ; chaque traduction est vérifiée sur le statut, le code, le message et l'identifiant de corrélation.
 */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.ControleurDeTest.class)
@Import({SecurityConfig.class, GlobalExceptionHandlerTest.ControleurDeTest.class})
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final String UTILISATEUR = "eeeeeeee-0000-0000-0000-000000000028";
    private static final UUID ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000028");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @MockBean
    private Lanceur lanceur;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    /** Ce que le contrôleur de test exécute : chaque test y place l'exception à lever. */
    interface Lanceur {
        void lancer() throws Exception;
    }

    record CorpsDeTest(@NotBlank(message = "Le titre est obligatoire") String titre, CategorieService categorie, UUID cible,
                       List<String> etiquettes) {
    }

    @RestController
    @RequestMapping("/test/erreurs")
    static class ControleurDeTest {

        private final Lanceur lanceur;

        ControleurDeTest(Lanceur lanceur) {
            this.lanceur = lanceur;
        }

        @GetMapping("/lever")
        String lever() throws Exception {
            lanceur.lancer();
            return "ok";
        }

        @PostMapping("/corps")
        String corps(@Valid @RequestBody CorpsDeTest corps) {
            return "ok";
        }

        @GetMapping(path = "/json", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> json() {
            return Map.of("resultat", "ok");
        }

        @GetMapping("/chemin/{id}")
        String chemin(@PathVariable UUID id) {
            return "ok";
        }

        @GetMapping("/parametre")
        String parametre(@RequestParam("periode") StatutDemande periode) {
            return "ok";
        }

        @PostMapping(path = "/multipart", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        String multipart(@RequestPart("fichier") MultipartFile fichier) {
            return "ok";
        }

        @PutMapping("/admin")
        @PreAuthorize("hasRole('ADMIN')")
        String admin() {
            return "ok";
        }
    }

    // --- Refus du domaine ------------------------------------------------------------------------------------------------

    static Stream<Arguments> refusDuDomaine() {
        return Stream.of(
            // 400 : saisie invalide
            Arguments.of(new DevisInvalideException("Montant hors bornes"), 400, "DEVIS_INVALIDE", "Montant hors bornes"),
            Arguments.of(new EvaluationInvalideException("Note hors bornes"), 400, "EVALUATION_INVALIDE", "Note hors bornes"),
            Arguments.of(new LitigeInvalideException("Motif absent"), 400, "LITIGE_INVALIDE", "Motif absent"),
            Arguments.of(DecisionKycInvalideException.motifObligatoire(), 400, "DECISION_KYC_INVALIDE",
                "Le motif est obligatoire pour refuser une pièce d'identité"),
            Arguments.of(DocumentKycInvalideException.vide(), 400, "DOCUMENT_KYC_INVALIDE", "Le document est vide"),
            Arguments.of(MessageVocalInvalideException.vide(), 400, "MESSAGE_VOCAL_INVALIDE", "Le message vocal est vide"),
            Arguments.of(new CoordonneesInvalidesException("Latitude invalide"), 400, "COORDONNEES_INVALIDES", "Latitude invalide"),
            Arguments.of(new RayonRechercheInvalideException("Rayon invalide"), 400, "RAYON_RECHERCHE_INVALIDE", "Rayon invalide"),
            Arguments.of(new PeriodeHeatmapInvalideException("7j, 30j"), 400, "PERIODE_INVALIDE",
                "Période invalide : valeurs acceptées 7j, 30j"),
            Arguments.of(new PeriodeStatistiquesInvalideException("tout, 7j"), 400, "PERIODE_INVALIDE",
                "Période invalide : valeurs acceptées tout, 7j"),
            Arguments.of(new PlageCohortesInvalideException("Plage à l'envers"), 400, "PLAGE_COHORTES_INVALIDE", "Plage à l'envers"),
            Arguments.of(new RoleInscriptionInterditException(UserRole.ADMIN), 400, "ROLE_INSCRIPTION_INTERDIT",
                "Le rôle ADMIN ne peut pas être choisi à l'inscription"),
            Arguments.of(new QuartierInconnuException(), 400, "QUARTIER_INCONNU",
                "Quartier inconnu : choisissez un quartier de la liste"),
            // 401
            Arguments.of(new InvalidCredentialsException(), 401, "IDENTIFIANTS_INVALIDES", "Email ou mot de passe incorrect"),
            Arguments.of(new SessionRevoqueeException(), 401, "SESSION_REVOQUEE", "Session révoquée : veuillez vous reconnecter"),
            Arguments.of(new CompteDesactiveException(), 403, "COMPTE_DESACTIVE", "Compte désactivé"),
            // 403 : accès refusé
            Arguments.of(AccesDemandeRefuseException.demandeInaccessible(), 403, "ACCES_REFUSE", "Demande inaccessible"),
            Arguments.of(AccesDemandeRefuseException.compteDesactive(), 403, "COMPTE_DESACTIVE", "Compte désactivé"),
            Arguments.of(AccesKycRefuseException.compteDesactive(), 403, "COMPTE_DESACTIVE", "Compte désactivé"),
            Arguments.of(new AccesConversationRefuseException(), 403, "ACCES_REFUSE", "Conversation inaccessible"),
            Arguments.of(AccesUtilisateurRefuseException.administrateurNonModifiable(), 403, "ACCES_REFUSE",
                "Le statut d'un administrateur ne peut pas être modifié"),
            // 404 : ressource introuvable
            Arguments.of(new UtilisateurIntrouvableException(), 404, "UTILISATEUR_INTROUVABLE", "Utilisateur introuvable"),
            Arguments.of(new DemandeIntrouvableException(ID), 404, "DEMANDE_INTROUVABLE", "Demande introuvable"),
            Arguments.of(new PrestataireIntrouvableException(ID), 404, "PRESTATAIRE_INTROUVABLE", "Prestataire introuvable"),
            Arguments.of(new QuartierIntrouvableException(ID), 404, "QUARTIER_INTROUVABLE", "Quartier introuvable"),
            Arguments.of(new LitigeIntrouvableException(), 404, "LITIGE_INTROUVABLE", "Litige introuvable"),
            Arguments.of(new SequestreIntrouvableException(), 404, "SEQUESTRE_INTROUVABLE",
                "Aucun séquestre sur cette demande : aucun devis n'y a été accepté"),
            Arguments.of(new DossierKycIntrouvableException(), 404, "DOSSIER_KYC_INTROUVABLE",
                "Aucune pièce d'identité soumise par cet utilisateur"),
            Arguments.of(new MessageVocalIntrouvableException(), 404, "MESSAGE_VOCAL_INTROUVABLE",
                "Ce message n'est pas un message vocal"),
            // 409 : conflit
            Arguments.of(new TransitionStatutInvalideException(StatutDemande.ANNULEE, StatutDemande.EN_COURS), 409,
                "TRANSITION_STATUT_INVALIDE", "Cette demande est annulée : son statut ne peut plus changer"),
            Arguments.of(new UserAlreadyExistsException("a@exemple.test"), 409, "COMPTE_EXISTANT",
                "Un compte existe déjà avec l'adresse : a@exemple.test"),
            Arguments.of(ConflitDevisException.devisModifie(), 409, "MODIFICATION_CONCURRENTE",
                "Ce devis vient d'être modifié : rechargez-le avant de recommencer"),
            Arguments.of(ConflitKycException.examenEnCours(), 409, "KYC_EN_COURS_D_EXAMEN",
                "Votre pièce d'identité est en cours d'examen : attendez la décision avant d'en soumettre une autre"),
            Arguments.of(new ConflitEvaluationException(ConflitEvaluationException.Motif.DEJA_SOUMISE), 409,
                "EVALUATION_DEJA_SOUMISE", "Vous avez déjà évalué cette demande"),
            Arguments.of(new ConflitLitigeException(ConflitLitigeException.Motif.LITIGE_EN_COURS, "Un litige est en cours"), 409,
                "LITIGE_EN_COURS", "Un litige est en cours"),
            Arguments.of(new ConflitSequestreException(ConflitSequestreException.Motif.DEJA_REGLE, "Fonds déjà réglés"), 409,
                "FONDS_DEJA_REGLES", "Fonds déjà réglés"),
            Arguments.of(new ConflitSuiviException(StatutDemande.OUVERTE), 409, "SUIVI_HORS_INTERVENTION",
                "Le suivi n'est possible que pendant l'intervention : cette demande est ouverte"),
            // 413
            Arguments.of(new DocumentKycTropVolumineuxException(), 413, "DOCUMENT_KYC_TROP_VOLUMINEUX",
                "Le document dépasse la taille maximale de 5 Mo"),
            Arguments.of(new MessageVocalTropVolumineuxException(), 413, "MESSAGE_VOCAL_TROP_VOLUMINEUX",
                "Le message vocal dépasse la taille maximale de 2 Mo"));
    }

    @ParameterizedTest(name = "{1} {2} : {0}")
    @MethodSource("refusDuDomaine")
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("refus du domaine : le statut de sa famille, son code, son message, jamais 500")
    void refusDuDomaine(Exception refus, int statut, String code, String message) throws Exception {
        doThrow(refus).when(lanceur).lancer();

        JsonNode corps = erreur(lever(), statut, code);

        assertThat(corps.get("message").asText()).isEqualTo(message);
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("jeton révoqué (#29) : 401 avec le défi Bearer invalid_token (RFC 6750) ; identifiants refusés : 401 sans défi")
    void defiDuJetonRevoque() throws Exception {
        doThrow(new SessionRevoqueeException()).when(lanceur).lancer();
        erreur(lever().andExpect(header().string("WWW-Authenticate", "Bearer error=\"invalid_token\"")), 401,
            "SESSION_REVOQUEE");

        doThrow(new InvalidCredentialsException()).when(lanceur).lancer();
        erreur(lever().andExpect(header().doesNotExist("WWW-Authenticate")), 401, "IDENTIFIANTS_INVALIDES");
    }

    @Test
    @WithMockUser(username = UTILISATEUR)
    @DisplayName("positions trop rapprochées : 429, code stable et Retry-After en secondes arrondies au-dessus")
    void publicationTropFrequente() throws Exception {
        doThrow(new PublicationTropFrequenteException(Duration.ofSeconds(10), Duration.ofMillis(1_500))).when(lanceur).lancer();

        ResultActions reponse = lever().andExpect(header().string("Retry-After", "2"));

        erreur(reponse, 429, "PUBLICATION_TROP_FREQUENTE");
    }

    // --- Requêtes refusées par Spring MVC et Spring Security ---------------------------------------------------------

    @Nested
    @DisplayName("requêtes refusées par Spring MVC et Spring Security")
    class RequetesRefusees {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("route inconnue : 404 ROUTE_INCONNUE (500 avant #28)")
        void routeInconnue() throws Exception {
            erreur(mvc.perform(get("/test/erreurs/inexistante")), 404, "ROUTE_INCONNUE");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("méthode non prise en charge : 405, méthodes acceptées dans Allow et dans le message (500 avant #28)")
        void methodeNonAutorisee() throws Exception {
            JsonNode corps = erreur(mvc.perform(delete("/test/erreurs/lever")).andExpect(header().string("Allow", "GET")),
                405, "METHODE_NON_AUTORISEE");

            assertThat(corps.get("message").asText()).isEqualTo("Méthode non autorisée sur cette adresse : méthodes acceptées GET");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("format de réponse non acceptable : 406, le corps d'erreur reste du JSON (500 avant #28)")
        void formatNonAcceptable() throws Exception {
            erreur(mvc.perform(get("/test/erreurs/json").accept(MediaType.APPLICATION_XML)), 406, "FORMAT_NON_ACCEPTABLE");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un refus reste du JSON même si le client n'accepte que du XML")
        void refusEnJsonQuelQueSoitAccept() throws Exception {
            doThrow(new UtilisateurIntrouvableException()).when(lanceur).lancer();

            erreur(mvc.perform(get("/test/erreurs/lever").accept(MediaType.APPLICATION_XML)), 404, "UTILISATEUR_INTROUVABLE");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("type de contenu non pris en charge : 415, types attendus dans Accept et dans le message")
        void typeNonSupporte() throws Exception {
            JsonNode corps = erreur(mvc.perform(post("/test/erreurs/corps").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(header().exists("Accept")), 415, "TYPE_CONTENU_NON_SUPPORTE");

            assertThat(corps.get("message").asText()).startsWith("Type de contenu non pris en charge : attendu application/json");
        }

        @ParameterizedTest(name = "« {0} »")
        @CsvSource(delimiter = '|', value = {"{", "''", "[1, 2]", "\"texte\""})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("corps absent ou JSON illisible : 400 CORPS_ILLISIBLE")
        void corpsIllisible(String corps) throws Exception {
            JsonNode erreur = erreur(envoyer(corps), 400, "CORPS_ILLISIBLE");

            assertThat(erreur.get("message").asText()).isEqualTo("Corps de requête invalide");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "{\"titre\": \"Fuite\\u0000\"}|Le champ « titre » contient un caractère nul (U+0000), qui n'est pas accepté",
            "{\"titre\": \"x\", \"etiquettes\": [\"a\", \"b\\u0000\"]}|Le champ « etiquettes » contient un caractère nul (U+0000), qui n'est pas accepté",
            "{\"titre\": \"x\", \"cible\": \"pas-un-uuid\"}|Valeur invalide pour « cible »",
            "{\"titre\": {\"a\": 1}}|Valeur invalide pour « titre »",
            "{\"titre\": \"\"}|Le titre est obligatoire"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("champ du corps invalide (caractère nul, type, énumération, contrainte) : 400 VALIDATION_ECHOUEE, sans la valeur reçue")
        void champInvalide(String corps, String message) throws Exception {
            JsonNode erreur = erreur(envoyer(corps), 400, "VALIDATION_ECHOUEE");

            assertThat(erreur.get("message").asText()).isEqualTo(message);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("valeur hors d'une énumération dans le corps : 400 VALIDATION_ECHOUEE avec les valeurs acceptées")
        void enumerationInvalide() throws Exception {
            JsonNode erreur = erreur(envoyer("{\"titre\": \"x\", \"categorie\": \"INCONNUE\"}"), 400, "VALIDATION_ECHOUEE");

            assertThat(erreur.get("message").asText()).isEqualTo("Valeur invalide pour « categorie » : valeurs acceptées "
                + Stream.of(CategorieService.values()).map(Enum::name).collect(Collectors.joining(", ")));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("texte sans caractère nul : accepté (témoin du refus précédent)")
        void texteSansCaractereNul() throws Exception {
            envoyer("{\"titre\": \"Fuite sous l'évier, très urgente\", \"etiquettes\": [\"cuisine\"]}")
                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("paramètre de chemin d'un mauvais type : 400 PARAMETRE_INVALIDE, sans la valeur reçue")
        void parametreDeCheminInvalide() throws Exception {
            JsonNode corps = erreur(mvc.perform(get("/test/erreurs/chemin/pas-un-uuid")), 400, "PARAMETRE_INVALIDE");

            assertThat(corps.get("message").asText()).isEqualTo("Valeur invalide pour « id »");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("paramètre de requête hors d'une énumération : 400 PARAMETRE_INVALIDE avec les valeurs acceptées")
        void parametreDeRequeteInvalide() throws Exception {
            JsonNode corps = erreur(mvc.perform(get("/test/erreurs/parametre").param("periode", "HIER")), 400, "PARAMETRE_INVALIDE");

            assertThat(corps.get("message").asText())
                .isEqualTo("Valeur invalide pour « periode » : valeurs acceptées OUVERTE, EN_COURS, TERMINEE, ANNULEE");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("paramètre de requête ou partie de formulaire absent : 400 PARAMETRE_MANQUANT")
        void parametreManquant() throws Exception {
            assertThat(erreur(mvc.perform(get("/test/erreurs/parametre")), 400, "PARAMETRE_MANQUANT").get("message").asText())
                .isEqualTo("Paramètre « periode » manquant");
            assertThat(erreur(mvc.perform(multipart("/test/erreurs/multipart")), 400, "PARAMETRE_MANQUANT").get("message").asText())
                .isEqualTo("Partie « fichier » manquante dans le formulaire multipart");
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "CLIENT")
        @DisplayName("@PreAuthorize refusé par la vraie configuration de sécurité : 403 ACCES_REFUSE")
        void preAuthorizeRefuse() throws Exception {
            JsonNode corps = erreur(mvc.perform(put("/test/erreurs/admin")), 403, "ACCES_REFUSE");

            assertThat(corps.get("message").asText()).isEqualTo("Accès refusé");
        }

        @Test
        @WithMockUser(username = UTILISATEUR, roles = "ADMIN")
        @DisplayName("@PreAuthorize accordé : la route répond (témoin)")
        void preAuthorizeAccorde() throws Exception {
            mvc.perform(put("/test/erreurs/admin")).andExpect(status().isOk());
        }

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
            "BAD_REQUEST, REQUETE_INVALIDE", "UNAUTHORIZED, NON_AUTHENTIFIE", "FORBIDDEN, ACCES_REFUSE",
            "NOT_FOUND, ROUTE_INCONNUE", "METHOD_NOT_ALLOWED, METHODE_NON_AUTORISEE", "NOT_ACCEPTABLE, FORMAT_NON_ACCEPTABLE",
            "CONFLICT, REQUETE_INVALIDE", "GONE, REQUETE_INVALIDE", "PAYLOAD_TOO_LARGE, CONTENU_TROP_VOLUMINEUX",
            "UNSUPPORTED_MEDIA_TYPE, TYPE_CONTENU_NON_SUPPORTE", "I_AM_A_TEAPOT, REQUETE_INVALIDE"})
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("exception de Spring qui porte un statut 4xx sans gestionnaire dédié : son statut, un code selon le statut, sa raison jamais renvoyée")
        void exceptionDeSpringAvecStatut(HttpStatus statut, String code) throws Exception {
            doThrow(new ResponseStatusException(statut, "raison interne à ne pas renvoyer")).when(lanceur).lancer();

            JsonNode corps = erreur(lever(), statut.value(), code);

            assertThat(corps.toString()).doesNotContain("raison interne");
        }
    }

    // --- Erreurs internes --------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("erreurs internes")
    class ErreursInternes {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("exception imprévue : 500 sans aucun détail ; journalisée en ERROR avec l'identifiant de corrélation et la trace")
        void journaliseeSansDetailDansLaReponse(CapturedOutput journal) throws Exception {
            doThrow(new IllegalStateException("détail interne : SELECT * FROM users WHERE email = 'a@exemple.test'"))
                .when(lanceur).lancer();

            MvcResult resultat = lever().andReturn();
            JsonNode corps = erreur(resultat, 500, "ERREUR_INTERNE");
            String correlation = corps.get("correlationId").asText();

            assertThat(corps.get("message").asText()).isEqualTo("Une erreur interne est survenue");
            assertThat(champs(corps)).containsExactly("code", "correlationId", "message", "status", "timestamp");
            assertThat(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("détail", "SELECT", "users", "IllegalState", "Exception", "com.kartier", "a@exemple.test");
            assertThat(journal.getOut())
                .contains("ERROR")
                .contains("Erreur interne 500 (correlationId=" + correlation + ") sur GET /test/erreurs/lever")
                .contains("java.lang.IllegalStateException: détail interne")
                .contains("at com.kartier.web.config.GlobalExceptionHandlerTest");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("erreur d'accès aux données (contrainte de la base) : 500 journalisé, rien de la base dans la réponse")
        void erreurDeLaBase(CapturedOutput journal) throws Exception {
            doThrow(new DataIntegrityViolationException("value too long for type character varying(150) ; table users"))
                .when(lanceur).lancer();

            MvcResult resultat = lever().andReturn();
            JsonNode corps = erreur(resultat, 500, "ERREUR_INTERNE");

            assertThat(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("varying", "users", "150");
            assertThat(journal.getOut()).contains("correlationId=" + corps.get("correlationId").asText())
                .contains("DataIntegrityViolationException: value too long");
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("exception de Spring qui porte un statut 5xx : son statut, journalisée, sa raison jamais renvoyée")
        void exceptionDeSpringEn5xx(CapturedOutput journal) throws Exception {
            doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "raison interne")).when(lanceur).lancer();

            JsonNode corps = erreur(lever(), 503, "SERVICE_INDISPONIBLE");

            assertThat(corps.toString()).doesNotContain("raison interne");
            assertThat(journal.getOut()).contains("Erreur interne 503 (correlationId=" + corps.get("correlationId").asText());
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un refus (4xx) n'est jamais journalisé en ERROR")
        void refusNonJournaliseEnErreur(CapturedOutput journal) throws Exception {
            doThrow(new UtilisateurIntrouvableException()).when(lanceur).lancer();

            String correlation = erreur(lever(), 404, "UTILISATEUR_INTROUVABLE").get("correlationId").asText();

            assertThat(journal.getOut().lines().filter(ligne -> ligne.contains(correlation)))
                .noneMatch(ligne -> ligne.contains("ERROR"));
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("client déconnecté pendant la réponse : rien n'est écrit, et ce n'est pas une erreur du serveur")
        void clientDeconnecte(CapturedOutput journal) throws Exception {
            doThrow(new IOException("Broken pipe")).when(lanceur).lancer();

            MvcResult resultat = lever().andReturn();

            assertThat(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(journal.getOut()).doesNotContain("Erreur interne");
        }
    }

    // --- Identifiant de corrélation ---------------------------------------------------------------------------------------

    @Nested
    @DisplayName("identifiant de corrélation")
    class Correlation {

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("le même identifiant dans l'en-tête, le corps d'erreur et le contexte de journalisation pendant le traitement")
        void memeIdentifiantPartout() throws Exception {
            List<String> pendantLeTraitement = new ArrayList<>();
            doAnswer(appel -> {
                pendantLeTraitement.add(MDC.get(IdentifiantCorrelation.CLE_MDC));
                throw new UtilisateurIntrouvableException();
            }).when(lanceur).lancer();

            MvcResult resultat = lever().andReturn();
            String entete = resultat.getResponse().getHeader(IdentifiantCorrelation.ENTETE);

            assertThat(entete).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
            assertThat(json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("correlationId").asText()).isEqualTo(entete);
            assertThat(pendantLeTraitement).containsExactly(entete);
            assertThat(MDC.get(IdentifiantCorrelation.CLE_MDC)).as("contexte vidé après la requête").isNull();
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("une réponse réussie porte aussi l'en-tête ; deux requêtes, deux identifiants")
        void unIdentifiantParRequete() throws Exception {
            String premier = lever().andExpect(status().isOk()).andReturn().getResponse().getHeader(IdentifiantCorrelation.ENTETE);
            String second = lever().andExpect(status().isOk()).andReturn().getResponse().getHeader(IdentifiantCorrelation.ENTETE);

            assertThat(premier).isNotBlank();
            assertThat(second).isNotBlank().isNotEqualTo(premier);
        }

        @Test
        @WithMockUser(username = UTILISATEUR)
        @DisplayName("un identifiant envoyé par le client est ignoré : le serveur tire le sien")
        void identifiantDuClientIgnore() throws Exception {
            String forge = "forge\nERROR faux journal";

            String recu = mvc.perform(get("/test/erreurs/lever").header(IdentifiantCorrelation.ENTETE, forge))
                .andReturn().getResponse().getHeader(IdentifiantCorrelation.ENTETE);

            assertThat(recu).isNotEqualTo(forge).doesNotContain("ERROR");
        }

        @Test
        @DisplayName("requête refusée par la sécurité avant tout contrôleur : l'en-tête est déjà posé")
        void avantLaSecurite() throws Exception {
            mvc.perform(get("/test/erreurs/lever")).andExpect(status().isForbidden())
                .andExpect(header().exists(IdentifiantCorrelation.ENTETE));
        }
    }

    // --- Taille des envois refusée par le conteneur (constat de #60) ------------------------------------------------------

    @Nested
    @DisplayName("envoi multipart au-delà de la limite du conteneur : le message de l'envoi visé")
    class LimiteDuConteneur {

        private final GlobalExceptionHandler gestionnaire = new GlobalExceptionHandler();

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource(delimiter = '|', value = {
            "/api/v1/messages/audio|MESSAGE_VOCAL_TROP_VOLUMINEUX|Le message vocal dépasse la taille maximale de 2 Mo",
            "/api/v1/messages/audio;x=1|MESSAGE_VOCAL_TROP_VOLUMINEUX|Le message vocal dépasse la taille maximale de 2 Mo",
            "/api/v1/prestataires/kyc/submit|DOCUMENT_KYC_TROP_VOLUMINEUX|Le document dépasse la taille maximale de 5 Mo",
            "/api/v1/autre/envoi|CONTENU_TROP_VOLUMINEUX|La requête dépasse la taille maximale acceptée"})
        void selonLeChemin(String chemin, String code, String message) {
            var reponse = gestionnaire.envoiTropVolumineux(new MaxUploadSizeExceededException(5L * 1024 * 1024),
                new MockHttpServletRequest("POST", chemin));

            assertThat(reponse.getStatusCode().value()).isEqualTo(413);
            assertThat(reponse.getBody()).isNotNull();
            assertThat(reponse.getBody().code()).isEqualTo(code);
            assertThat(reponse.getBody().message()).isEqualTo(message);
            assertThat(reponse.getBody().correlationId()).isNotBlank();
        }
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private ResultActions lever() throws Exception {
        return mvc.perform(get("/test/erreurs/lever"));
    }

    private ResultActions envoyer(String corps) throws Exception {
        return mvc.perform(post("/test/erreurs/corps").contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private JsonNode erreur(ResultActions reponse, int statut, String code) throws Exception {
        return erreur(reponse.andReturn(), statut, code);
    }

    /** Vérifie la forme commune de toute erreur : statut, JSON, code, corrélation identique à l'en-tête. */
    private JsonNode erreur(MvcResult resultat, int statut, String code) throws Exception {
        assertThat(resultat.getResponse().getStatus()).as("statut HTTP").isEqualTo(statut);
        assertThat(resultat.getResponse().getContentType()).as("type de contenu").startsWith(MediaType.APPLICATION_JSON_VALUE);
        JsonNode corps = json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(corps.get("status").asInt()).isEqualTo(statut);
        assertThat(corps.get("code").asText()).isEqualTo(code);
        assertThat(corps.get("message").asText()).isNotBlank();
        assertThat(corps.get("timestamp").asText()).isNotBlank();
        assertThat(corps.get("correlationId").asText())
            .isEqualTo(resultat.getResponse().getHeader(IdentifiantCorrelation.ENTETE))
            .isNotBlank();
        return corps;
    }

    private static List<String> champs(JsonNode corps) {
        List<String> noms = new ArrayList<>();
        corps.fieldNames().forEachRemaining(noms::add);
        return noms.stream().sorted().toList();
    }
}

package com.kartier.web.config;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.kartier.domain.exception.AccesRefuseException;
import com.kartier.domain.exception.AuthentificationRefuseeException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.exception.TropDeTentativesException;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.RessourceIntrouvableException;
import com.kartier.domain.exception.SaisieInvalideException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.web.controller.KycController;
import com.kartier.web.dto.response.AudioResponse;
import com.kartier.web.dto.response.CodeErreurHttp;
import com.kartier.web.dto.response.CodeErreurHttp.ErreurParDefaut;
import com.kartier.web.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.util.DisconnectedClientHelper;
import org.springframework.web.util.UrlPathHelper;

import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Traduction centrale des erreurs en réponses HTTP (#28). Trois règles :
 * <ol>
 *   <li><b>Un refus prévisible n'est jamais un 500.</b> Les refus du domaine ({@link RefusMetierException}) sont traduits
 *       par famille, une seule fois : saisie invalide 400, authentification 401, accès refusé 403, ressource introuvable 404,
 *       conflit 409 (plus 413 et 429, cas particuliers). Les refus de Spring MVC et de Spring Security (route ou méthode
 *       inconnue, corps illisible, paramètre invalide…) gardent leur statut 4xx.</li>
 *   <li><b>Toute autre erreur est une erreur interne journalisée.</b> Niveau ERROR, avec la trace complète et
 *       l'identifiant de corrélation ({@link IdentifiantCorrelation}) ; la réponse ne porte que le message générique,
 *       le code et cet identifiant : aucun détail interne (classe, SQL, table, valeur) ne sort du serveur.</li>
 *   <li><b>Un seul format.</b> Tout corps d'erreur est un {@link ErrorResponse} JSON, avec un code stable
 *       ({@link CodeRefus} ou {@link CodeErreurHttp}), quel que soit l'en-tête {@code Accept} du client.</li>
 * </ol>
 * Un message ne renvoie jamais une valeur reçue (identifiant, méthode, texte) : seulement le nom du champ ou du
 * paramètre, et les valeurs acceptées.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger JOURNAL = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final UrlPathHelper CHEMINS = new UrlPathHelper();

    /** Défi d'un 401 sur un jeton refusé (RFC 6750 §3.1). */
    static final String DEFI_JETON_REVOQUE = "Bearer error=\"invalid_token\"";

    /** Seul envoi de pièce d'identité : la limite du conteneur y est celle du domaine (5 Mo). */
    private static final String SOUMISSION_KYC = KycController.CHEMIN + KycController.SOUMISSION;

    // --- Refus du domaine : une famille, un statut ----------------------------------------------------------------------

    /** Saisie refusée par le domaine : valeur hors bornes, texte absent ou trop long, format non accepté. */
    @ExceptionHandler(SaisieInvalideException.class)
    public ResponseEntity<ErrorResponse> saisieInvalide(SaisieInvalideException ex, HttpServletRequest requete) {
        return refus(HttpStatus.BAD_REQUEST, ex, requete);
    }

    /** Authentification refusée : identifiants incorrects à la connexion, sans dire lequel ; jeton révoqué (#29). */
    @ExceptionHandler(AuthentificationRefuseeException.class)
    public ResponseEntity<ErrorResponse> authentificationRefusee(AuthentificationRefuseeException ex,
                                                                 HttpServletRequest requete) {
        return refus(HttpStatus.UNAUTHORIZED, ex, requete);
    }

    /**
     * Jeton authentique qui ne décrit plus le compte (#29) : 401 avec le défi {@code WWW-Authenticate} du schéma Bearer
     * (RFC 6750 §3.1, {@code invalid_token}) ; le client se reconnecte.
     */
    @ExceptionHandler(SessionRevoqueeException.class)
    public ResponseEntity<ErrorResponse> sessionRevoquee(SessionRevoqueeException ex, HttpServletRequest requete) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.set(HttpHeaders.WWW_AUTHENTICATE, DEFI_JETON_REVOQUE);
        return reponse(HttpStatus.UNAUTHORIZED, ex.getCode().name(), ex.getMessage(), requete, entetes);
    }

    /** Tout refus d'accès du domaine (demande #21, conversation #22, rôle relu en base #24…). */
    @ExceptionHandler(AccesRefuseException.class)
    public ResponseEntity<ErrorResponse> accesRefuse(AccesRefuseException ex, HttpServletRequest requete) {
        return refus(HttpStatus.FORBIDDEN, ex, requete);
    }

    /** Toute ressource absente signalée par le domaine (prestataire du Trust Score #6, compte administré #28…). */
    @ExceptionHandler(RessourceIntrouvableException.class)
    public ResponseEntity<ErrorResponse> ressourceIntrouvable(RessourceIntrouvableException ex, HttpServletRequest requete) {
        return refus(HttpStatus.NOT_FOUND, ex, requete);
    }

    /** État de la ressource incompatible avec l'opération, ou modification concurrente. */
    @ExceptionHandler(ConflitException.class)
    public ResponseEntity<ErrorResponse> conflit(ConflitException ex, HttpServletRequest requete) {
        return refus(HttpStatus.CONFLICT, ex, requete);
    }

    /** Pièce d'identité (#8) ou message vocal (#12) au-delà de la taille maximale, selon le domaine ou le contrôleur. */
    @ExceptionHandler({DocumentKycTropVolumineuxException.class, MessageVocalTropVolumineuxException.class})
    public ResponseEntity<ErrorResponse> tropVolumineux(RefusMetierException ex, HttpServletRequest requete) {
        return refus(HttpStatus.PAYLOAD_TOO_LARGE, ex, requete);
    }

    /**
     * Positions d'une même demande trop rapprochées (#11) : 429, avec l'attente restante en secondes entières
     * arrondies au-dessus dans {@code Retry-After} (au moins 1).
     */
    @ExceptionHandler(PublicationTropFrequenteException.class)
    public ResponseEntity<ErrorResponse> publicationTropFrequente(PublicationTropFrequenteException ex,
                                                                  HttpServletRequest requete) {
        return tropDeRequetes(ex.getAttente(), ex.getCode().name(), ex.getMessage(), requete);
    }

    /**
     * Trop d'échecs de connexion pour une IP ou un compte (#35) : 429 et {@code Retry-After}, comme ci-dessus.
     * Le corps ne dit pas laquelle des deux clés est bloquée, ni si le compte visé existe.
     */
    @ExceptionHandler(TropDeTentativesException.class)
    public ResponseEntity<ErrorResponse> tropDeTentatives(TropDeTentativesException ex,
                                                          HttpServletRequest requete) {
        return tropDeRequetes(ex.getAttente(), ex.getCode().name(), ex.getMessage(), requete);
    }

    /** 429 avec l'attente restante en secondes entières arrondies au-dessus (au moins 1). */
    private ResponseEntity<ErrorResponse> tropDeRequetes(Duration attente, String code, String message,
                                                         HttpServletRequest requete) {
        long secondes = Math.max(1, (attente.toNanos() + 999_999_999L) / 1_000_000_000L);
        HttpHeaders entetes = new HttpHeaders();
        entetes.set(HttpHeaders.RETRY_AFTER, String.valueOf(secondes));
        return reponse(HttpStatus.TOO_MANY_REQUESTS, code, message, requete, entetes);
    }

    // --- Requête refusée par Spring MVC ou Spring Security -----------------------------------------------------------

    /** Contraintes du corps ({@code @Valid}) non respectées : les messages des champs en faute. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException ex, HttpServletRequest requete) {
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .filter(Objects::nonNull)
            .collect(Collectors.joining(", "));
        return reponse(CodeErreurHttp.VALIDATION_ECHOUEE,
            message.isEmpty() ? CodeErreurHttp.VALIDATION_ECHOUEE.messageParDefaut() : message, requete);
    }

    /**
     * Corps illisible ou champ d'un mauvais type : erreur du client (400), pas du serveur. Un champ nommé (valeur d'un
     * mauvais type, valeur inconnue d'une énumération, texte avec un caractère nul) donne {@code VALIDATION_ECHOUEE} et
     * un message qui nomme le champ ; pour une énumération, il liste les valeurs acceptées. La valeur reçue n'est jamais
     * renvoyée.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> corpsIllisible(HttpMessageNotReadableException ex, HttpServletRequest requete) {
        if (premiereCause(ex, MismatchedInputException.class) instanceof MismatchedInputException mauvaisType) {
            String champ = champ(mauvaisType);
            if (!champ.isEmpty()) {
                Class<?> type = mauvaisType.getTargetType();
                String message = "Valeur invalide pour « " + champ + " »";
                if (type != null && type.isEnum()) {
                    message += " : valeurs acceptées " + valeursAcceptees(type);
                }
                return reponse(CodeErreurHttp.VALIDATION_ECHOUEE, message, requete);
            }
        }
        if (premiereCause(ex, JsonSansCaractereNul.CaractereNulException.class) instanceof JsonMappingException nul) {
            String champ = champ(nul);
            return reponse(CodeErreurHttp.VALIDATION_ECHOUEE, (champ.isEmpty() ? "Un texte" : "Le champ « " + champ + " »")
                + " contient un caractère nul (U+0000), qui n'est pas accepté", requete);
        }
        return reponse(CodeErreurHttp.CORPS_ILLISIBLE, CodeErreurHttp.CORPS_ILLISIBLE.messageParDefaut(), requete);
    }

    /**
     * Paramètre de chemin ou de requête d'un type invalide (identifiant qui n'est pas un UUID, statut inconnu).
     * Pour un enum, ou une liste d'enums (statuts répétés d'une file d'examen, #9), le message liste les valeurs
     * acceptées ; la valeur reçue n'est jamais renvoyée.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> parametreInvalide(MethodArgumentTypeMismatchException ex, HttpServletRequest requete) {
        String message = "Valeur invalide pour « " + ex.getName() + " »";
        Class<?> type = typeAttendu(ex);
        if (type != null && type.isEnum()) {
            message += " : valeurs acceptées " + valeursAcceptees(type);
        }
        return reponse(CodeErreurHttp.PARAMETRE_INVALIDE, message, requete);
    }

    /** Paramètre de requête ou champ de formulaire obligatoire absent ({@code conversationId} d'un message vocal…). */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> parametreManquant(MissingServletRequestParameterException ex,
                                                           HttpServletRequest requete) {
        return reponse(CodeErreurHttp.PARAMETRE_MANQUANT, "Paramètre « " + ex.getParameterName() + " » manquant", requete);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> partieManquante(MissingServletRequestPartException ex, HttpServletRequest requete) {
        return reponse(CodeErreurHttp.PARAMETRE_MANQUANT,
            "Partie « " + ex.getRequestPartName() + " » manquante dans le formulaire multipart", requete);
    }

    /**
     * Requête au-delà de {@code spring.servlet.multipart.max-file-size} ou {@code max-request-size}, refusée par le
     * conteneur avant d'atteindre un contrôleur. Le message est celui de l'envoi visé (constat de #60) : message vocal
     * (2 Mo), pièce d'identité (5 Mo, la limite du conteneur) ; ailleurs, un message générique.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> envoiTropVolumineux(MaxUploadSizeExceededException ex, HttpServletRequest requete) {
        String chemin = CHEMINS.getPathWithinApplication(requete);
        RefusMetierException limite = chemin.equals(AudioResponse.CHEMIN) || chemin.startsWith(AudioResponse.CHEMIN + "/")
            ? new MessageVocalTropVolumineuxException()
            : chemin.equals(SOUMISSION_KYC) ? new DocumentKycTropVolumineuxException() : null;
        if (limite == null) {
            return reponse(CodeErreurHttp.CONTENU_TROP_VOLUMINEUX, CodeErreurHttp.CONTENU_TROP_VOLUMINEUX.messageParDefaut(),
                requete);
        }
        return refus(HttpStatus.PAYLOAD_TOO_LARGE, limite, requete);
    }

    /** Corps multipart illisible (frontière absente, flux tronqué) : erreur du client. */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> multipartIllisible(MultipartException ex, HttpServletRequest requete) {
        return reponse(CodeErreurHttp.CORPS_ILLISIBLE, "Formulaire multipart illisible", requete);
    }

    /** Type de contenu non pris en charge : 415, avec les types attendus dans le message et l'en-tête {@code Accept}. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> typeNonSupporte(HttpMediaTypeNotSupportedException ex, HttpServletRequest requete) {
        String acceptes = ex.getSupportedMediaTypes().stream()
            .map(Object::toString)
            .collect(Collectors.joining(", "));
        return reponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, CodeErreurHttp.TYPE_CONTENU_NON_SUPPORTE.name(),
            CodeErreurHttp.TYPE_CONTENU_NON_SUPPORTE.messageParDefaut() + (acceptes.isEmpty() ? "" : " : attendu " + acceptes),
            requete, ex.getHeaders());
    }

    /** La route existe, pas pour cette méthode : 405, avec les méthodes acceptées dans le message et l'en-tête {@code Allow}. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> methodeNonAutorisee(HttpRequestMethodNotSupportedException ex,
                                                             HttpServletRequest requete) {
        String acceptees = ex.getSupportedHttpMethods() == null ? "" : ex.getSupportedHttpMethods().stream()
            .map(Object::toString)
            .sorted()
            .collect(Collectors.joining(", "));
        return reponse(HttpStatus.METHOD_NOT_ALLOWED, CodeErreurHttp.METHODE_NON_AUTORISEE.name(),
            CodeErreurHttp.METHODE_NON_AUTORISEE.messageParDefaut() + (acceptees.isEmpty() ? "" : " : méthodes acceptées " + acceptees),
            requete, ex.getHeaders());
    }

    /**
     * Refus de {@code @PreAuthorize} (rôle du jeton insuffisant) : 403. Sans ce gestionnaire, le gestionnaire générique
     * en faisait un 500 (constaté sur les endpoints d'administration, #8 ; voir aussi #28).
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> accesRefuseParLaSecurite(AccessDeniedException ex, HttpServletRequest requete) {
        return reponse(HttpStatus.FORBIDDEN, CodeRefus.ACCES_REFUSE.name(), "Accès refusé", requete, HttpHeaders.EMPTY);
    }

    // --- Tout le reste -------------------------------------------------------------------------------------------------

    /**
     * Toute autre exception. Une exception de Spring qui porte un statut 4xx ({@link org.springframework.web.ErrorResponse})
     * garde son statut et ses en-têtes, avec le code et le message par défaut de ce statut : route inconnue
     * ({@code NoResourceFoundException}, 404 {@code ROUTE_INCONNUE}, un 500 avant #28), format de réponse non acceptable
     * (406 {@code FORMAT_NON_ACCEPTABLE}, corps JSON malgré l'en-tête {@code Accept}), en-tête obligatoire absent,
     * validation de paramètre… Un gestionnaire dédié n'existe que pour un message plus précis. Un client qui a fermé la
     * connexion n'attend plus rien : rien n'est écrit, et ce n'est pas une erreur du serveur. Tout le reste est une erreur
     * interne : journalisée (ERROR, trace, identifiant de corrélation), et répondue sans aucun détail.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> erreurNonPrevue(Exception ex, HttpServletRequest requete) {
        if (ex instanceof org.springframework.web.ErrorResponse spring && spring.getStatusCode().is4xxClientError()) {
            ErreurParDefaut defaut = CodeErreurHttp.pourStatut(spring.getStatusCode());
            return reponse(spring.getStatusCode(), defaut.code(), defaut.message(), requete, spring.getHeaders());
        }
        if (DisconnectedClientHelper.isClientDisconnectedException(ex)) {
            JOURNAL.debug("Client déconnecté pendant {} {} : {}", requete.getMethod(), chemin(requete), ex.toString());
            return null;
        }
        HttpStatusCode statut = ex instanceof org.springframework.web.ErrorResponse spring
            && spring.getStatusCode().is5xxServerError() ? spring.getStatusCode() : HttpStatus.INTERNAL_SERVER_ERROR;
        String correlation = IdentifiantCorrelation.de(requete);
        JOURNAL.error("Erreur interne {} (correlationId={}) sur {} {}", statut.value(), correlation, requete.getMethod(),
            chemin(requete), ex);
        ErreurParDefaut defaut = CodeErreurHttp.pourStatut(statut);
        return reponse(statut, defaut.code(), defaut.message(), requete, HttpHeaders.EMPTY);
    }

    // --- Construction des réponses -------------------------------------------------------------------------------------

    private static ResponseEntity<ErrorResponse> refus(HttpStatus statut, RefusMetierException ex, HttpServletRequest requete) {
        return reponse(statut, ex.getCode().name(), ex.getMessage(), requete, HttpHeaders.EMPTY);
    }

    private static ResponseEntity<ErrorResponse> reponse(CodeErreurHttp code, String message, HttpServletRequest requete) {
        return reponse(code.statut(), code.name(), message, requete, HttpHeaders.EMPTY);
    }

    /**
     * Le type de contenu est fixé (JSON) : un corps d'erreur s'écrit même si l'en-tête {@code Accept} du client ne le
     * prévoit pas, au lieu d'échouer à son tour (et de laisser le conteneur répondre une page d'erreur sans le format de
     * l'API). Un refus (4xx) est journalisé en DEBUG, sans son message : il n'est pas une erreur du serveur.
     */
    private static ResponseEntity<ErrorResponse> reponse(HttpStatusCode statut, String code, String message,
                                                         HttpServletRequest requete, HttpHeaders entetes) {
        String correlation = IdentifiantCorrelation.de(requete);
        if (statut.is4xxClientError()) {
            JOURNAL.debug("Refus {} {} (correlationId={}) sur {} {}", statut.value(), code, correlation, requete.getMethod(),
                chemin(requete));
        }
        return ResponseEntity.status(statut)
            .headers(entetes)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse.of(statut.value(), code, message, correlation));
    }

    private static String chemin(HttpServletRequest requete) {
        return CHEMINS.getPathWithinApplication(requete);
    }

    /** Première exception de la chaîne des causes qui est du type demandé ; {@code null} sinon. */
    private static Throwable premiereCause(Throwable erreur, Class<? extends Throwable> type) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return cause;
            }
        }
        return null;
    }

    /** Chemin du champ en faute dans le corps (« adresse.ville ») ; vide si l'erreur ne porte sur aucun champ nommé. */
    private static String champ(JsonMappingException erreur) {
        return erreur.getPath().stream()
            .map(JsonMappingException.Reference::getFieldName)
            .filter(Objects::nonNull)
            .collect(Collectors.joining("."));
    }

    private static String valeursAcceptees(Class<?> enumeration) {
        return Arrays.stream(enumeration.getEnumConstants())
            .map(Object::toString)
            .collect(Collectors.joining(", "));
    }

    /** Type d'un paramètre, ou de ses éléments s'il s'agit d'un tableau ou d'une collection. */
    private static Class<?> typeAttendu(MethodArgumentTypeMismatchException ex) {
        Class<?> type = ex.getRequiredType();
        if (type != null && type.isArray()) {
            return type.getComponentType();
        }
        if ((type == null || !type.isEnum()) && ex.getParameter() != null) {
            return ex.getParameter().nested().getNestedParameterType();
        }
        return type;
    }
}

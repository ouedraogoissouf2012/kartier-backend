package com.kartier.web.config;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.kartier.domain.exception.AccesRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.DecisionKycInvalideException;
import com.kartier.domain.exception.DevisInvalideException;
import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import com.kartier.domain.exception.EvaluationInvalideException;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.exception.PeriodeHeatmapInvalideException;
import com.kartier.domain.exception.PeriodeStatistiquesInvalideException;
import com.kartier.domain.exception.PlageCohortesInvalideException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.exception.RayonRechercheInvalideException;
import com.kartier.domain.exception.RessourceIntrouvableException;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.exception.UserAlreadyExistsException;
import com.kartier.web.dto.response.ErrorResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUserAlreadyExists(UserAlreadyExistsException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(InvalidCredentialsException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(ErrorResponse.of(401, ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining(", "));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, message));
    }

    /** Tout refus d'accès du domaine (demande #21, conversation #22…) : 403. */
    @ExceptionHandler(AccesRefuseException.class)
    public ResponseEntity<ErrorResponse> handleAccesRefuse(AccesRefuseException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(ErrorResponse.of(403, ex.getMessage()));
    }

    /** Toute ressource absente signalée par le domaine (prestataire du Trust Score #6…) : 404. */
    @ExceptionHandler(RessourceIntrouvableException.class)
    public ResponseEntity<ErrorResponse> handleRessourceIntrouvable(RessourceIntrouvableException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ErrorResponse.of(404, ex.getMessage()));
    }

    @ExceptionHandler(TransitionStatutInvalideException.class)
    public ResponseEntity<ErrorResponse> handleTransitionStatutInvalide(TransitionStatutInvalideException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** État du devis ou de sa demande incompatible avec l'opération, ou modification concurrente (#49). */
    @ExceptionHandler(ConflitDevisException.class)
    public ResponseEntity<ErrorResponse> handleConflitDevis(ConflitDevisException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** Saisie d'un devis refusée par le domaine (#49). */
    @ExceptionHandler(DevisInvalideException.class)
    public ResponseEntity<ErrorResponse> handleDevisInvalide(DevisInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Demande non terminée, sans autre participant, note déjà donnée ou délai écoulé (#7, #25). */
    @ExceptionHandler(ConflitEvaluationException.class)
    public ResponseEntity<ErrorResponse> handleConflitEvaluation(ConflitEvaluationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** Saisie d'une évaluation refusée par le domaine (#7). */
    @ExceptionHandler(EvaluationInvalideException.class)
    public ResponseEntity<ErrorResponse> handleEvaluationInvalide(EvaluationInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Demande hors intervention : le prestataire n'y publie pas de position (#11). */
    @ExceptionHandler(ConflitSuiviException.class)
    public ResponseEntity<ErrorResponse> handleConflitSuivi(ConflitSuiviException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** Coordonnées GPS hors bornes ou non finies (#11). */
    @ExceptionHandler(CoordonneesInvalidesException.class)
    public ResponseEntity<ErrorResponse> handleCoordonneesInvalides(CoordonneesInvalidesException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Période de la heatmap hors de 7j, 30j, 90j (#15) : le message liste les valeurs acceptées, jamais la valeur reçue. */
    @ExceptionHandler(PeriodeHeatmapInvalideException.class)
    public ResponseEntity<ErrorResponse> handlePeriodeHeatmapInvalide(PeriodeHeatmapInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /**
     * Période des statistiques du prestataire hors de tout, 7j, 30j, 90j (#27) : le message liste les valeurs acceptées,
     * jamais la valeur reçue.
     */
    @ExceptionHandler(PeriodeStatistiquesInvalideException.class)
    public ResponseEntity<ErrorResponse> handlePeriodeStatistiquesInvalide(PeriodeStatistiquesInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /**
     * Plage de cohortes refusée (#17) : mois mal écrit, à l'envers, trop longue, avant 2000 ou après le mois en cours. Le
     * message ne renvoie jamais la valeur reçue.
     */
    @ExceptionHandler(PlageCohortesInvalideException.class)
    public ResponseEntity<ErrorResponse> handlePlageCohortesInvalide(PlageCohortesInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Rayon de recherche non fini (#13). */
    @ExceptionHandler(RayonRechercheInvalideException.class)
    public ResponseEntity<ErrorResponse> handleRayonRechercheInvalide(RayonRechercheInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /**
     * Positions d'une même demande trop rapprochées (#11) : 429, avec l'attente restante en secondes entières
     * arrondies au-dessus dans {@code Retry-After} (au moins 1).
     */
    @ExceptionHandler(PublicationTropFrequenteException.class)
    public ResponseEntity<ErrorResponse> handlePublicationTropFrequente(PublicationTropFrequenteException ex) {
        long secondes = Math.max(1, (ex.getAttente().toNanos() + 999_999_999L) / 1_000_000_000L);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(secondes))
            .body(ErrorResponse.of(429, ex.getMessage()));
    }

    @ExceptionHandler(RoleInscriptionInterditException.class)
    public ResponseEntity<ErrorResponse> handleRoleInscriptionInterdit(RoleInscriptionInterditException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** État du dossier KYC incompatible (examen en cours, déjà validé, déjà décidé) ou modification concurrente (#8). */
    @ExceptionHandler(ConflitKycException.class)
    public ResponseEntity<ErrorResponse> handleConflitKyc(ConflitKycException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** Pièce d'identité vide ou d'un format non accepté (#8). */
    @ExceptionHandler(DocumentKycInvalideException.class)
    public ResponseEntity<ErrorResponse> handleDocumentKycInvalide(DocumentKycInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Décision d'un administrateur refusée par le domaine : refus sans motif, motif sur une validation (#8). */
    @ExceptionHandler(DecisionKycInvalideException.class)
    public ResponseEntity<ErrorResponse> handleDecisionKycInvalide(DecisionKycInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Pièce d'identité au-delà de la taille maximale, selon le domaine (#8). */
    @ExceptionHandler(DocumentKycTropVolumineuxException.class)
    public ResponseEntity<ErrorResponse> handleDocumentKycTropVolumineux(DocumentKycTropVolumineuxException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(ErrorResponse.of(413, ex.getMessage()));
    }

    /**
     * État de la demande ou du litige incompatible (demande non contestable, litige déjà en cours ou tranché, retrait
     * définitif, transition impossible, délai non écoulé) ou modification concurrente (#9).
     */
    @ExceptionHandler(ConflitLitigeException.class)
    public ResponseEntity<ErrorResponse> handleConflitLitige(ConflitLitigeException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /**
     * État du séquestre incompatible (aucun paiement reçu, fonds déjà réglés, prestation non terminée, litige en cours ou
     * tranché) ou modification concurrente (#5).
     */
    @ExceptionHandler(ConflitSequestreException.class)
    public ResponseEntity<ErrorResponse> handleConflitSequestre(ConflitSequestreException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(409, ex.getMessage()));
    }

    /** Saisie d'un litige ou d'une décision refusée par le domaine (#9). */
    @ExceptionHandler(LitigeInvalideException.class)
    public ResponseEntity<ErrorResponse> handleLitigeInvalide(LitigeInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Message vocal vide, d'un format non accepté, illisible, sans échantillon ou trop long (#12). */
    @ExceptionHandler(MessageVocalInvalideException.class)
    public ResponseEntity<ErrorResponse> handleMessageVocalInvalide(MessageVocalInvalideException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
    }

    /** Message vocal au-delà de la taille maximale, selon le domaine ou le contrôleur (#12). */
    @ExceptionHandler(MessageVocalTropVolumineuxException.class)
    public ResponseEntity<ErrorResponse> handleMessageVocalTropVolumineux(MessageVocalTropVolumineuxException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(ErrorResponse.of(413, ex.getMessage()));
    }

    /**
     * Requête au-delà de {@code spring.servlet.multipart.max-file-size} ou {@code max-request-size}, refusée par le
     * conteneur avant d'atteindre un contrôleur (#8). Même message que la limite du domaine, qui a la même valeur.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(ErrorResponse.of(413, new DocumentKycTropVolumineuxException().getMessage()));
    }

    /** Paramètre de requête ou champ de formulaire obligatoire absent ({@code conversationId} d'un message vocal…). */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, "Paramètre « " + ex.getParameterName() + " » manquant"));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(MissingServletRequestPartException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, "Partie « " + ex.getRequestPartName() + " » manquante dans le formulaire multipart"));
    }

    /** Corps multipart illisible (frontière absente, flux tronqué) : erreur du client. */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> handleMultipart(MultipartException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, "Formulaire multipart illisible"));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        String acceptes = ex.getSupportedMediaTypes().stream()
            .map(Object::toString)
            .collect(Collectors.joining(", "));
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
            .body(ErrorResponse.of(415, "Type de contenu non pris en charge" + (acceptes.isEmpty() ? "" : " : attendu " + acceptes)));
    }

    /**
     * Paramètre de chemin ou de requête d'un type invalide (identifiant qui n'est pas un UUID, statut inconnu).
     * Pour un enum, ou une liste d'enums (statuts répétés d'une file d'examen, #9), le message liste les valeurs
     * acceptées ; la valeur reçue n'est jamais renvoyée.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String message = "Valeur invalide pour « " + ex.getName() + " »";
        Class<?> type = typeAttendu(ex);
        if (type != null && type.isEnum()) {
            message += " : valeurs acceptées " + Arrays.stream(type.getEnumConstants())
                .map(Object::toString)
                .collect(Collectors.joining(", "));
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ErrorResponse.of(400, message));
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

    /**
     * Refus de {@code @PreAuthorize} (rôle insuffisant) : 403. Sans ce gestionnaire, le gestionnaire générique
     * ci-dessous le transformait en 500 (constaté sur les endpoints d'administration, #8 ; voir aussi #28).
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(ErrorResponse.of(403, "Accès refusé"));
    }

    /**
     * Corps JSON illisible ou valeur hors du type attendu : erreur du client (400), pas du serveur.
     * Pour un enum, le message liste les valeurs acceptées sans renvoyer la valeur reçue.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        String message = "Corps de requête invalide";
        if (ex.getCause() instanceof InvalidFormatException invalide
            && invalide.getTargetType() != null && invalide.getTargetType().isEnum()) {
            String champ = invalide.getPath().stream()
                .map(JsonMappingException.Reference::getFieldName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("."));
            String valeurs = Arrays.stream(invalide.getTargetType().getEnumConstants())
                .map(Object::toString)
                .collect(Collectors.joining(", "));
            message = "Valeur invalide pour « " + champ + " » : valeurs acceptées " + valeurs;
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, message));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ErrorResponse.of(500, "Une erreur interne est survenue"));
    }
}

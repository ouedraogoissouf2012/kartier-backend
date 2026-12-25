package com.kartier.web.config;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.kartier.domain.exception.AccesRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.DevisInvalideException;
import com.kartier.domain.exception.EvaluationInvalideException;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.exception.RessourceIntrouvableException;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.exception.UserAlreadyExistsException;
import com.kartier.web.dto.response.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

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

    @ExceptionHandler(RoleInscriptionInterditException.class)
    public ResponseEntity<ErrorResponse> handleRoleInscriptionInterdit(RoleInscriptionInterditException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponse.of(400, ex.getMessage()));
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

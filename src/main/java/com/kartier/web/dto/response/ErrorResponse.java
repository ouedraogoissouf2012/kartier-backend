package com.kartier.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * Corps de toute réponse d'erreur de l'API (#28). Les champs {@code status}, {@code message} et {@code timestamp} existaient
 * avant #28 et gardent leur sens ; {@code code} et {@code correlationId} sont ajoutés. Un client réagit au {@code code}
 * (stable), affiche le {@code message} (rédigé pour l'utilisateur, en français) ou le remplace par sa traduction du code,
 * et transmet le {@code correlationId} au support.
 */
@Schema(name = "ErrorResponse", description = "Corps de toute réponse d'erreur (4xx, 5xx). Voir l'ADR 0009.")
public record ErrorResponse(
    @Schema(description = "Statut HTTP de la réponse, répété dans le corps.", example = "409")
    int status,

    @Schema(description = "Code stable de l'erreur : un client réagit ou traduit selon ce code, jamais selon le texte du "
        + "message. La liste des valeurs fait partie du contrat ; une valeur inconnue d'un client doit être traitée selon le "
        + "statut HTTP. Une erreur interne (5xx) porte ERREUR_INTERNE ou SERVICE_INDISPONIBLE.",
        example = "TRANSITION_STATUT_INVALIDE")
    String code,

    @Schema(description = "Message en français, rédigé pour l'utilisateur. Jamais de détail interne : une erreur 5xx porte "
        + "toujours « Une erreur interne est survenue ».", example = "Une demande annulée ne peut pas être acceptée")
    String message,

    @Schema(description = "Date et heure du serveur à laquelle l'erreur a été produite.")
    LocalDateTime timestamp,

    @Schema(description = "Identifiant de corrélation de la requête, également renvoyé dans l'en-tête X-Correlation-Id. "
        + "Il retrouve la trace d'une erreur interne dans le journal du serveur.",
        example = "3f2a1c4e-8b7d-4e21-9a51-0c6b2d7e9f10")
    String correlationId
) {

    public static ErrorResponse of(int status, String code, String message, String correlationId) {
        return new ErrorResponse(status, code, message, LocalDateTime.now(), correlationId);
    }
}

package com.kartier.web.dto.response;

import com.kartier.domain.exception.CodeRefus;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * Codes d'erreur produits par la couche HTTP elle-même (#28) : requête mal formée, route ou méthode inconnue, erreur
 * interne… Les refus du domaine portent leur propre {@link CodeRefus}. Les deux énumérations n'ont aucun nom en commun
 * ({@code CodesErreurTest}) : le champ {@code code} d'un {@link ErrorResponse} vaut le nom d'une constante de l'une ou de
 * l'autre, et l'OpenAPI publie leur réunion.
 */
public enum CodeErreurHttp {

    /** 400 : requête refusée par Spring MVC pour une raison qu'aucun code plus précis ne décrit. */
    REQUETE_INVALIDE(HttpStatus.BAD_REQUEST, "Requête invalide"),
    /** 400 : corps absent, JSON mal formé, formulaire multipart illisible. */
    CORPS_ILLISIBLE(HttpStatus.BAD_REQUEST, "Corps de requête invalide"),
    /** 400 : un champ du corps est invalide (contrainte non respectée, valeur d'un mauvais type, caractère nul). */
    VALIDATION_ECHOUEE(HttpStatus.BAD_REQUEST, "Saisie invalide"),
    /** 400 : paramètre de chemin ou de requête d'un type invalide (identifiant qui n'est pas un UUID, valeur inconnue). */
    PARAMETRE_INVALIDE(HttpStatus.BAD_REQUEST, "Paramètre invalide"),
    /** 400 : paramètre de requête ou partie de formulaire obligatoire absent. */
    PARAMETRE_MANQUANT(HttpStatus.BAD_REQUEST, "Paramètre manquant"),
    /** 401 : authentification requise (réservé : les requêtes sans jeton relèvent de #90). */
    NON_AUTHENTIFIE(HttpStatus.UNAUTHORIZED, "Authentification requise"),
    /** 404 : aucune route de l'API ne correspond à cette adresse. */
    ROUTE_INCONNUE(HttpStatus.NOT_FOUND, "Adresse inconnue : aucune route de l'API ne lui correspond"),
    /** 405 : la route existe, pas pour cette méthode ; l'en-tête {@code Allow} liste les méthodes acceptées. */
    METHODE_NON_AUTORISEE(HttpStatus.METHOD_NOT_ALLOWED, "Méthode non autorisée sur cette adresse"),
    /** 406 : aucun format de réponse acceptable pour le client (l'API répond en JSON). */
    FORMAT_NON_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Format de réponse non disponible : l'API répond en JSON"),
    /** 410 : route retirée ; le message désigne la route de remplacement. */
    ROUTE_RETIREE(HttpStatus.GONE, "Route retirée"),
    /** 413 : requête au-delà de la taille maximale acceptée par le serveur. */
    CONTENU_TROP_VOLUMINEUX(HttpStatus.PAYLOAD_TOO_LARGE, "La requête dépasse la taille maximale acceptée"),
    /** 415 : type de contenu non pris en charge ; l'en-tête {@code Accept} liste les types attendus. */
    TYPE_CONTENU_NON_SUPPORTE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Type de contenu non pris en charge"),
    /** 500 : erreur interne, journalisée (niveau ERROR) avec l'identifiant de corrélation ; aucun détail n'est renvoyé. */
    ERREUR_INTERNE(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur interne est survenue"),
    /** 503 : service momentanément indisponible ; journalisé comme une erreur interne. */
    SERVICE_INDISPONIBLE(HttpStatus.SERVICE_UNAVAILABLE, "Service momentanément indisponible : réessayez plus tard");

    private final HttpStatus statut;
    private final String messageParDefaut;

    CodeErreurHttp(HttpStatus statut, String messageParDefaut) {
        this.statut = statut;
        this.messageParDefaut = messageParDefaut;
    }

    public HttpStatus statut() {
        return statut;
    }

    /** Message destiné à l'utilisateur quand le gestionnaire n'en rédige pas de plus précis. */
    public String messageParDefaut() {
        return messageParDefaut;
    }

    /**
     * Code et message d'une erreur dont seul le statut est connu (exception de Spring qui porte son statut, sans
     * gestionnaire dédié). Un 403 est un refus d'accès ({@link CodeRefus#ACCES_REFUSE}), comme ceux du domaine.
     */
    public static ErreurParDefaut pourStatut(HttpStatusCode statut) {
        if (statut.value() == HttpStatus.FORBIDDEN.value()) {
            return new ErreurParDefaut(CodeRefus.ACCES_REFUSE.name(), "Accès refusé");
        }
        CodeErreurHttp code = switch (statut.value()) {
            case 401 -> NON_AUTHENTIFIE;
            case 404 -> ROUTE_INCONNUE;
            case 405 -> METHODE_NON_AUTORISEE;
            case 406 -> FORMAT_NON_ACCEPTABLE;
            case 413 -> CONTENU_TROP_VOLUMINEUX;
            case 415 -> TYPE_CONTENU_NON_SUPPORTE;
            case 503 -> SERVICE_INDISPONIBLE;
            default -> statut.is4xxClientError() ? REQUETE_INVALIDE : ERREUR_INTERNE;
        };
        return new ErreurParDefaut(code.name(), code.messageParDefaut());
    }

    /** Code et message par défaut d'un statut HTTP. */
    public record ErreurParDefaut(String code, String message) {
    }
}

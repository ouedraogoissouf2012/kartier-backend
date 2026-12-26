package com.kartier.domain.exception;

/**
 * Le quartier désigné dans une saisie n'existe pas (#28) : 400, {@link CodeRefus#QUARTIER_INCONNU}. C'est la saisie qui
 * est invalide, pas l'adresse demandée : un identifiant inconnu dans le corps n'est pas une ressource introuvable (404),
 * qui désigne l'identifiant de l'URL ({@link QuartierIntrouvableException}). Les quartiers sont une liste publique : rien
 * à cacher sur leur existence, contrairement à un compte (ADR 0007).
 */
public class QuartierInconnuException extends SaisieInvalideException {

    public QuartierInconnuException() {
        super(CodeRefus.QUARTIER_INCONNU, "Quartier inconnu : choisissez un quartier de la liste");
    }
}

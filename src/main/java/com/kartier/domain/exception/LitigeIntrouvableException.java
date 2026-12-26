package com.kartier.domain.exception;

/**
 * Aucun litige ne porte cet identifiant (#9), traduit en 404. Réservé aux administrateurs : un participant reçoit
 * {@link AccesLitigeRefuseException#litigeInaccessible()}, qui ne distingue pas un litige inexistant d'un litige
 * d'autrui.
 */
public class LitigeIntrouvableException extends RessourceIntrouvableException {
    public LitigeIntrouvableException() {
        super(CodeRefus.LITIGE_INTROUVABLE, "Litige introuvable");
    }
}

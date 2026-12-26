package com.kartier.domain.exception;

/**
 * Refus d'une action d'administration sur un compte (#28), traduit en 403 comme tout {@link AccesRefuseException} : la
 * cible n'est pas permise à cette action, quel que soit l'administrateur qui la demande.
 */
public final class AccesUtilisateurRefuseException extends AccesRefuseException {

    private AccesUtilisateurRefuseException(String message) {
        super(message);
    }

    /** Un administrateur n'en désactive ni n'en réactive un autre, ni lui-même : aucun compte d'administration ne se perd ainsi. */
    public static AccesUtilisateurRefuseException administrateurNonModifiable() {
        return new AccesUtilisateurRefuseException("Le statut d'un administrateur ne peut pas être modifié");
    }
}

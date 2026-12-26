package com.kartier.domain.exception;

/**
 * L'utilisateur ne participe pas à la demande, ou son rôle ne l'autorise pas à cette action (#21) ; à la création, le
 * compte n'est pas un client actif, ou le prestataire visé n'est pas un prestataire actif (#24).
 */
public class AccesDemandeRefuseException extends AccesRefuseException {
    public AccesDemandeRefuseException(String message) {
        super(message);
    }

    /** Création par un compte qui n'est pas client en base (prestataire, administrateur, compte inconnu). */
    public static AccesDemandeRefuseException reserveAuxClients() {
        return new AccesDemandeRefuseException("Seul un client peut créer une demande");
    }

    /** Client désactivé dont le jeton est encore valide (#29). */
    public static AccesDemandeRefuseException compteDesactive() {
        return new AccesDemandeRefuseException("Compte désactivé");
    }

    /**
     * Le prestataire visé n'existe pas, n'est pas prestataire ou est désactivé. Un seul message pour les trois cas : un
     * client ne doit pas apprendre si un identifiant désigne un compte, ni lequel (même principe que #22, #49 et #9).
     */
    public static AccesDemandeRefuseException prestataireInaccessible() {
        return new AccesDemandeRefuseException("Prestataire inaccessible");
    }
}

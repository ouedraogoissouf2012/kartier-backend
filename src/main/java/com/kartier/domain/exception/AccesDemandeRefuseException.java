package com.kartier.domain.exception;

import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;

/**
 * L'utilisateur ne participe pas à la demande, ou son rôle ne l'autorise pas à cette action (#21) ; à la création, le
 * compte n'est pas un client actif, ou le prestataire visé n'est pas un prestataire actif (#24).
 */
public class AccesDemandeRefuseException extends AccesRefuseException {
    public AccesDemandeRefuseException(String message) {
        super(message);
    }

    private AccesDemandeRefuseException(CodeRefus code, String message) {
        super(code, message);
    }

    /**
     * Demande inexistante, ou à laquelle l'utilisateur ne participe pas : un seul refus pour les deux cas, un tiers ne doit
     * pas apprendre si un identifiant désigne une demande (même principe que les devis, les litiges, le séquestre et le
     * suivi : #22, #49, #9, #5, #11).
     */
    public static AccesDemandeRefuseException demandeInaccessible() {
        return new AccesDemandeRefuseException("Demande inaccessible");
    }

    /**
     * La transition existe, mais pas pour ce participant (un client qui voudrait accepter ou terminer sa demande).
     * Message sans nom de statut technique (#28).
     */
    public static AccesDemandeRefuseException transitionReservee(ParticipantDemande acteur, StatutDemande cible) {
        String qui = switch (acteur) {
            case CLIENT -> "client";
            case PRESTATAIRE -> "prestataire";
        };
        String action = switch (cible) {
            case OUVERTE -> "la rouvrir";
            case EN_COURS -> "l'accepter";
            case TERMINEE -> "la terminer";
            case ANNULEE -> "l'annuler";
        };
        return new AccesDemandeRefuseException("Le " + qui + " de la demande ne peut pas " + action);
    }

    /** Création par un compte qui n'est pas client en base (prestataire, administrateur, compte inconnu). */
    public static AccesDemandeRefuseException reserveAuxClients() {
        return new AccesDemandeRefuseException("Seul un client peut créer une demande");
    }

    /** Client désactivé dont le jeton est encore valide (#29). */
    public static AccesDemandeRefuseException compteDesactive() {
        return new AccesDemandeRefuseException(CodeRefus.COMPTE_DESACTIVE, "Compte désactivé");
    }

    /**
     * Le prestataire visé n'existe pas, n'est pas prestataire ou est désactivé. Un seul message pour les trois cas : un
     * client ne doit pas apprendre si un identifiant désigne un compte, ni lequel (même principe que #22, #49 et #9).
     */
    public static AccesDemandeRefuseException prestataireInaccessible() {
        return new AccesDemandeRefuseException("Prestataire inaccessible");
    }
}

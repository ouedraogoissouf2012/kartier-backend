package com.kartier.domain.exception;

/**
 * Refus d'accès à une session de consultation vidéo (#40), traduit en 403 comme tout {@link AccesRefuseException}.
 * Un tiers reçoit le même refus qu'un participant dont le rôle ne permet pas l'action : l'API ne lui apprend ni
 * l'existence de la session, ni qui y participe.
 */
public final class AccesSessionVideoRefuseException extends AccesRefuseException {

    private AccesSessionVideoRefuseException(String message) {
        super(message);
    }

    /** L'appelant ne participe pas à cette session, ou elle n'existe pas (anti-énumération, ADR 0007). */
    public static AccesSessionVideoRefuseException sessionInaccessible() {
        return new AccesSessionVideoRefuseException("Cette consultation vidéo ne vous est pas accessible");
    }

    /** Seul le destinataire de la proposition y répond ; l'initiateur ne se répond pas à lui-même. */
    public static AccesSessionVideoRefuseException reponseReserveeAuDestinataire() {
        return new AccesSessionVideoRefuseException(
            "Seule la personne invitée peut rejoindre ou décliner cette consultation vidéo");
    }

    /** Ouverture d'une session sur une demande dont l'appelant n'est ni le client ni le prestataire. */
    public static AccesSessionVideoRefuseException reserveeAuxParticipantsDeLaDemande() {
        return new AccesSessionVideoRefuseException(
            "Seuls le client et le prestataire de la demande peuvent ouvrir une consultation vidéo");
    }
}

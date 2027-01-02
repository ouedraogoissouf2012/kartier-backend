package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.video.StatutSessionVideo;

import java.time.Duration;

/**
 * L'état d'une session de consultation vidéo ne permet pas l'opération (#40), traduit en 409 : transition
 * impossible, session close, proposition expirée, session déjà ouverte sur la demande, ou modification concurrente.
 * Chaque cas a son {@link CodeRefus} (#28).
 */
public final class ConflitSessionVideoException extends ConflitException {

    private ConflitSessionVideoException(CodeRefus code, String message) {
        super(code, message);
    }

    /** La session ne peut pas passer à l'état demandé depuis le sien. */
    public static ConflitSessionVideoException transitionImpossible(StatutSessionVideo actuel,
                                                                    StatutSessionVideo cible) {
        return new ConflitSessionVideoException(CodeRefus.TRANSITION_SESSION_VIDEO_IMPOSSIBLE,
            "Cette consultation est " + actuel.libelle() + " : elle ne peut pas passer à « " + cible.libelle() + " »");
    }

    /** Un signal sur une session close : plus rien ne circule. */
    public static ConflitSessionVideoException sessionClose(StatutSessionVideo actuel) {
        return new ConflitSessionVideoException(CodeRefus.SESSION_VIDEO_CLOSE,
            "Cette consultation est " + actuel.libelle() + " : elle n'échange plus rien");
    }

    /** La proposition est restée sans réponse au-delà du délai. */
    public static ConflitSessionVideoException expiree(Duration delai) {
        return new ConflitSessionVideoException(CodeRefus.SESSION_VIDEO_EXPIREE,
            "Cette proposition de consultation a expiré faute de réponse sous " + delai.toMinutes()
                + " minutes : proposez-en une nouvelle");
    }

    /** Une session est déjà ouverte sur cette demande : une seule à la fois. */
    public static ConflitSessionVideoException sessionDejaOuverte() {
        return new ConflitSessionVideoException(CodeRefus.SESSION_VIDEO_DEJA_OUVERTE,
            "Une consultation vidéo est déjà en cours sur cette demande");
    }

    /** La demande n'est plus active : une consultation ne servirait aucun devis. */
    public static ConflitSessionVideoException demandeClose(StatutDemande statut) {
        return new ConflitSessionVideoException(CodeRefus.DEMANDE_CLOSE_POUR_CONSULTATION,
            "Cette demande est " + statut.libelle() + " : elle n'ouvre plus de consultation vidéo");
    }

    /** La demande n'a pas de second participant : il n'y a personne à inviter. */
    public static ConflitSessionVideoException aucunAutreParticipant() {
        return new ConflitSessionVideoException(CodeRefus.AUCUN_AUTRE_PARTICIPANT_A_CONSULTER,
            "Cette demande n'a pas encore de prestataire : il n'y a personne à inviter en consultation");
    }

    /** Une autre requête a modifié la session entre sa lecture et l'enregistrement. */
    public static ConflitSessionVideoException sessionModifiee() {
        return new ConflitSessionVideoException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Cette consultation vient d'être modifiée : rechargez-la avant de recommencer");
    }
}

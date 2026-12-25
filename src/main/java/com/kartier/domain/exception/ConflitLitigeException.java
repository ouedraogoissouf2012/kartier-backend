package com.kartier.domain.exception;

import java.util.Objects;

/**
 * L'état de la demande ou du litige ne permet pas l'opération (#9), traduit en 409 avec un message destiné à
 * l'utilisateur. Le {@link Motif} dit pourquoi, pour les tests et les clients qui veulent réagir au cas par cas.
 */
public class ConflitLitigeException extends RuntimeException {

    /** Raison du refus. */
    public enum Motif {
        /** La demande n'a pas été acceptée (OUVERTE) ou a été annulée : aucune prestation à contester. */
        DEMANDE_NON_ACCEPTEE,
        /** La demande n'a pas d'autre participant (prestataire disparu, ou client prestataire de sa propre demande). */
        AUCUNE_AUTRE_PARTIE,
        /** Demande terminée depuis trop longtemps. */
        DELAI_DE_SIGNALEMENT_DEPASSE,
        /** Un litige est déjà en cours sur la demande. */
        LITIGE_EN_COURS,
        /** Un litige a déjà été tranché sur la demande : la décision est définitive. */
        LITIGE_DEJA_TRANCHE,
        /** L'auteur a déjà retiré un litige sur cette demande : le retrait est définitif. */
        DESISTEMENT_DEFINITIF,
        /** La machine d'états ne permet pas cette transition depuis le statut actuel. */
        TRANSITION_IMPOSSIBLE,
        /** La transition existe, mais son délai minimal n'est pas écoulé. */
        DELAI_NON_ECOULE,
        /** Une autre requête a modifié le litige entre sa lecture et l'enregistrement. */
        MODIFICATION_CONCURRENTE
    }

    private final Motif motif;

    public ConflitLitigeException(Motif motif, String message) {
        super(message);
        this.motif = Objects.requireNonNull(motif, "motif");
    }

    public Motif getMotif() {
        return motif;
    }
}

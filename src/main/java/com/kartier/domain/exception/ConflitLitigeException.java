package com.kartier.domain.exception;

import java.util.Objects;

/**
 * L'état de la demande ou du litige ne permet pas l'opération (#9), traduit en 409 avec un message destiné à
 * l'utilisateur. Le {@link Motif} dit pourquoi, pour les tests et les clients qui veulent réagir au cas par cas.
 */
public class ConflitLitigeException extends ConflitException {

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
        super(code(Objects.requireNonNull(motif, "motif")), message);
        this.motif = motif;
    }

    /** Code stable de chaque motif (#28) ; le {@code switch} exhaustif oblige à en donner un à tout nouveau motif. */
    private static CodeRefus code(Motif motif) {
        return switch (motif) {
            case DEMANDE_NON_ACCEPTEE -> CodeRefus.DEMANDE_NON_ACCEPTEE;
            case AUCUNE_AUTRE_PARTIE -> CodeRefus.AUCUNE_AUTRE_PARTIE;
            case DELAI_DE_SIGNALEMENT_DEPASSE -> CodeRefus.DELAI_DE_SIGNALEMENT_DEPASSE;
            case LITIGE_EN_COURS -> CodeRefus.LITIGE_EN_COURS;
            case LITIGE_DEJA_TRANCHE -> CodeRefus.LITIGE_DEJA_TRANCHE;
            case DESISTEMENT_DEFINITIF -> CodeRefus.DESISTEMENT_DEFINITIF;
            case TRANSITION_IMPOSSIBLE -> CodeRefus.TRANSITION_LITIGE_IMPOSSIBLE;
            case DELAI_NON_ECOULE -> CodeRefus.DELAI_NON_ECOULE;
            case MODIFICATION_CONCURRENTE -> CodeRefus.MODIFICATION_CONCURRENTE;
        };
    }

    public Motif getMotif() {
        return motif;
    }
}

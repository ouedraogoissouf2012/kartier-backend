package com.kartier.domain.exception;

/**
 * L'état de la demande ou de sa revue ne permet pas cette évaluation (#7, #25). Traduite en 409 par la couche web,
 * avec le message du motif.
 */
public class ConflitEvaluationException extends ConflitException {

    /** Raison du refus ; son message est destiné à l'utilisateur. */
    public enum Motif {
        DEMANDE_NON_TERMINEE("La demande n'est pas terminée : elle ne peut pas encore être évaluée"),
        AUCUNE_AUTRE_PARTIE("Cette demande n'a pas d'autre participant à évaluer"),
        DEJA_SOUMISE("Vous avez déjà évalué cette demande"),
        DELAI_DEPASSE("Le délai d'évaluation de cette demande est écoulé");

        private final String message;

        Motif(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Motif motif;

    public ConflitEvaluationException(Motif motif) {
        super(code(motif), motif.message());
        this.motif = motif;
    }

    /** Code stable de chaque motif (#28) ; le {@code switch} exhaustif oblige à en donner un à tout nouveau motif. */
    private static CodeRefus code(Motif motif) {
        return switch (motif) {
            case DEMANDE_NON_TERMINEE -> CodeRefus.DEMANDE_NON_TERMINEE;
            case AUCUNE_AUTRE_PARTIE -> CodeRefus.AUCUNE_AUTRE_PARTIE;
            case DEJA_SOUMISE -> CodeRefus.EVALUATION_DEJA_SOUMISE;
            case DELAI_DEPASSE -> CodeRefus.DELAI_EVALUATION_DEPASSE;
        };
    }

    public Motif getMotif() {
        return motif;
    }
}

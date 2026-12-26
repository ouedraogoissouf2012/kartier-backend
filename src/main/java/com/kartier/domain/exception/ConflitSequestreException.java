package com.kartier.domain.exception;

import java.util.Objects;

/**
 * L'état du séquestre, de sa demande ou de ses litiges ne permet pas l'opération (#5), traduit en 409 avec un message
 * destiné à l'utilisateur. Le {@link Motif} dit pourquoi, pour les tests, les clients et le prestataire de paiement
 * (#4), qui doit réagir à un encaissement refusé.
 */
public class ConflitSequestreException extends ConflitException {

    /** Raison du refus. */
    public enum Motif {
        /** Aucun paiement reçu (séquestre en attente de paiement, ou annulé avant tout paiement) : rien à libérer. */
        PAIEMENT_NON_RECU,
        /** Les fonds ont déjà été réglés (libérés, remboursés ou répartis) : c'est définitif. */
        DEJA_REGLE,
        /** La prestation n'est pas terminée : les fonds restent bloqués. */
        PRESTATION_NON_TERMINEE,
        /** Un litige est en cours sur la demande : ni libération ni remboursement (#9). */
        LITIGE_EN_COURS,
        /** Un litige a été tranché : les fonds suivent sa décision, et elle seule (#9). */
        DECISION_A_APPLIQUER,
        /** Le montant reçu n'est pas celui du devis accepté : rien n'est enregistré, le prestataire de paiement doit le traiter. */
        MONTANT_NON_CONFORME,
        /** Un autre paiement a déjà été enregistré sur ce séquestre, ou cette référence sert déjà à un autre séquestre. */
        ENCAISSEMENT_EN_DOUBLE,
        /** La demande a déjà un séquestre (un seul devis accepté par demande, #49). */
        SEQUESTRE_EXISTANT,
        /** Une autre opération a modifié le séquestre entre sa lecture et l'enregistrement. */
        MODIFICATION_CONCURRENTE
    }

    private final Motif motif;

    public ConflitSequestreException(Motif motif, String message) {
        super(code(Objects.requireNonNull(motif, "motif")), message);
        this.motif = motif;
    }

    /** Code stable de chaque motif (#28) ; le {@code switch} exhaustif oblige à en donner un à tout nouveau motif. */
    private static CodeRefus code(Motif motif) {
        return switch (motif) {
            case PAIEMENT_NON_RECU -> CodeRefus.PAIEMENT_NON_RECU;
            case DEJA_REGLE -> CodeRefus.FONDS_DEJA_REGLES;
            case PRESTATION_NON_TERMINEE -> CodeRefus.DEMANDE_NON_TERMINEE;
            case LITIGE_EN_COURS -> CodeRefus.LITIGE_EN_COURS;
            case DECISION_A_APPLIQUER -> CodeRefus.DECISION_A_APPLIQUER;
            case MONTANT_NON_CONFORME -> CodeRefus.MONTANT_NON_CONFORME;
            case ENCAISSEMENT_EN_DOUBLE -> CodeRefus.ENCAISSEMENT_EN_DOUBLE;
            case SEQUESTRE_EXISTANT -> CodeRefus.SEQUESTRE_EXISTANT;
            case MODIFICATION_CONCURRENTE -> CodeRefus.MODIFICATION_CONCURRENTE;
        };
    }

    public Motif getMotif() {
        return motif;
    }
}

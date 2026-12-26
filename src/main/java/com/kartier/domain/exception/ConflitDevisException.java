package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;

/**
 * L'état du devis ou de sa demande ne permet pas l'opération (#49), traduit en 409 : devis qui n'est plus en
 * attente, devis expiré, demande terminée ou annulée, devis déjà accepté, ou modification concurrente détectée
 * à l'enregistrement. Recharger l'état avant de recommencer. Chaque cas a son {@link CodeRefus} (#28).
 */
public final class ConflitDevisException extends ConflitException {

    private ConflitDevisException(CodeRefus code, String message) {
        super(code, message);
    }

    /** @param echeance date d'expiration, déjà mise en forme pour l'utilisateur */
    public static ConflitDevisException expire(String echeance) {
        return new ConflitDevisException(CodeRefus.DEVIS_EXPIRE,
            "Ce devis a expiré le " + echeance + " : demandez-en un nouveau au prestataire");
    }

    /** Le devis n'est plus en attente : il a été accepté, refusé ou remplacé. */
    public static ConflitDevisException clos(StatutDevis statut, String participePasse) {
        return new ConflitDevisException(CodeRefus.DEVIS_CLOS,
            "Ce devis a déjà été " + statut.libelle() + " : il ne peut plus être " + participePasse);
    }

    /** Un devis a été accepté pour la demande : le prestataire ne le remplace plus. */
    public static ConflitDevisException dejaAccepte() {
        return new ConflitDevisException(CodeRefus.DEVIS_DEJA_ACCEPTE,
            "Un devis a déjà été accepté pour cette demande : il n'est plus modifiable");
    }

    /** La demande est terminée ou annulée. */
    public static ConflitDevisException demandeClose(StatutDemande statut) {
        return new ConflitDevisException(CodeRefus.DEMANDE_CLOSE,
            "Cette demande est " + statut.libelle() + " : elle n'accepte plus de devis");
    }

    /** Une autre requête a clos ce devis entre sa lecture et l'enregistrement. */
    public static ConflitDevisException devisModifie() {
        return new ConflitDevisException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Ce devis vient d'être modifié : rechargez-le avant de recommencer");
    }

    /** Une autre requête a proposé un devis pour la même demande entre sa lecture et l'enregistrement. */
    public static ConflitDevisException autreDevisPropose() {
        return new ConflitDevisException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Un autre devis vient d'être proposé pour cette demande : rechargez-la avant de recommencer");
    }
}

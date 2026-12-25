package com.kartier.domain.model.sequestre;

import java.util.Objects;
import java.util.UUID;

/**
 * Ordre de règlement d'un séquestre réglé (#5), à exécuter par le prestataire de paiement (#4) : verser sa part au
 * prestataire, rembourser la sienne au client (en remboursant l'encaissement d'origine).
 *
 * @param sequestreId           référence d'idempotence : le même ordre transmis deux fois ne doit être exécuté qu'une fois
 * @param partPrestataireXof    à verser au prestataire (0 si tout est remboursé)
 * @param partClientXof         à rembourser au client (0 si tout est versé au prestataire)
 * @param referenceEncaissement référence du paiement d'origine chez le prestataire de paiement
 */
public record OrdreReglement(UUID sequestreId, UUID demandeId, UUID prestataireId, long partPrestataireXof,
                             UUID clientId, long partClientXof, String referenceEncaissement) {

    public OrdreReglement {
        Objects.requireNonNull(sequestreId, "sequestreId");
        Objects.requireNonNull(demandeId, "demandeId");
        Objects.requireNonNull(prestataireId, "prestataireId");
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(referenceEncaissement, "referenceEncaissement");
        if (partPrestataireXof < 0 || partClientXof < 0 || partPrestataireXof + partClientXof == 0) {
            throw new IllegalArgumentException("Ordre de règlement sans montant, ou négatif : prestataire "
                + partPrestataireXof + ", client " + partClientXof);
        }
    }
}

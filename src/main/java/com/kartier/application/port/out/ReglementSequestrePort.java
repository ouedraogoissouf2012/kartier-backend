package com.kartier.application.port.out;

import com.kartier.domain.model.sequestre.OrdreReglement;

/**
 * Port sortant vers le prestataire de paiement (#4) : exécuter l'ordre de règlement d'un séquestre réglé (#5), verser sa
 * part au prestataire et rembourser la sienne au client.
 *
 * <p>Contrat que l'adapter de #4 doit tenir :
 * <ul>
 *   <li><b>idempotence</b> : {@link OrdreReglement#sequestreId()} est la référence de l'ordre ; transmis deux fois
 *       (deux instances de l'application, ou une transmission acceptée dont l'enregistrement a échoué), il n'est
 *       exécuté qu'une fois ;</li>
 *   <li>{@link Transmis} signifie que le prestataire de paiement a <b>accepté</b> l'ordre, pas que l'argent est
 *       arrivé : la confirmation de l'exécution reviendra à #4 ;</li>
 *   <li>{@link Indisponible} : rien n'a été transmis ; l'ordre reste à transmettre et sera repris au passage suivant.</li>
 * </ul>
 * Sans prestataire de paiement configuré, l'implémentation répond toujours {@link Indisponible}.
 */
public interface ReglementSequestrePort {

    ResultatTransmission transmettre(OrdreReglement ordre);

    /** Issue d'une transmission. */
    sealed interface ResultatTransmission permits Transmis, Indisponible {
    }

    /** Ordre accepté par le prestataire de paiement, sous sa {@code reference}. */
    record Transmis(String reference) implements ResultatTransmission {
    }

    /** Rien n'a été transmis, pour la {@code raison} donnée (aucun prestataire configuré, service indisponible…). */
    record Indisponible(String raison) implements ResultatTransmission {
    }
}

package com.kartier.application.port.in;

import java.util.UUID;

/**
 * Transmet au prestataire de paiement (#4) l'ordre de règlement d'un séquestre réglé (#5), et enregistre qu'il l'a
 * accepté. Sans prestataire configuré, rien n'est transmis et l'ordre reste à transmettre.
 */
public interface TransmettreReglementUseCase {

    /** Issue d'une transmission. */
    enum Issue {
        /** Le prestataire de paiement a accepté l'ordre ; {@code detail} : sa référence. */
        TRANSMIS,
        /** L'ordre avait déjà été transmis : rien n'est refait ; {@code detail} : la référence enregistrée. */
        DEJA_TRANSMIS,
        /** Rien n'a été transmis, l'ordre reste à transmettre ; {@code detail} : la raison. */
        INDISPONIBLE
    }

    record Resultat(Issue issue, String detail) {}

    Resultat execute(UUID sequestreId);
}

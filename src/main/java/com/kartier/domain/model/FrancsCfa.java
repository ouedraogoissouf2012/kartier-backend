package com.kartier.domain.model;

import java.util.Locale;

/**
 * Montants en francs CFA (XOF) dans les messages destinés aux utilisateurs : devis (#49), séquestres (#5). Le franc
 * CFA n'a pas de subdivision : un montant est un entier.
 */
public final class FrancsCfa {

    private FrancsCfa() {
    }

    /** « 25 000 FCFA » : milliers groupés par une espace simple, indépendamment de la locale du serveur. */
    public static String libelle(long montantXof) {
        return String.format(Locale.ROOT, "%,d", montantXof).replace(',', ' ') + " FCFA";
    }
}

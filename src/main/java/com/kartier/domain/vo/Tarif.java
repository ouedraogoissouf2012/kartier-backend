package com.kartier.domain.vo;

import com.kartier.domain.exception.TarifInvalideException;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.FrancsCfa;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Tarif annoncé d'un service, en francs CFA (XOF) ; les clients l'affichent par heure (#33, ADR 0014). Une instance est
 * toujours un nombre entier de francs (le franc CFA n'a pas de subdivision) compris entre {@value #MIN_XOF} et
 * {@value #MAX_XOF}, bornes comprises. Un service sans tarif (prix à discuter) n'a pas d'instance : l'absence n'est jamais
 * représentée par zéro.
 *
 * @param francsCfa le tarif, en francs entiers
 */
public record Tarif(long francsCfa) {

    /** Zéro n'est pas un prix : « à discuter » s'écrit sans tarif, et aucun devis ne propose moins d'un franc. */
    public static final long MIN_XOF = Devis.MONTANT_MIN_XOF;

    /** Un tarif qu'aucun devis ne pourrait proposer serait une annonce trompeuse : même borne de vraisemblance. */
    public static final long MAX_XOF = Devis.MONTANT_MAX_XOF;

    private static final BigDecimal MIN = BigDecimal.valueOf(MIN_XOF);
    private static final BigDecimal MAX = BigDecimal.valueOf(MAX_XOF);

    private static final String MESSAGE = "Tarif invalide : un nombre entier de francs CFA est attendu, de "
        + FrancsCfa.libelle(MIN_XOF) + " à " + FrancsCfa.libelle(MAX_XOF) + " (sans tarif : prix à discuter)";

    /** @throws TarifInvalideException si le tarif est hors de [{@value #MIN_XOF}, {@value #MAX_XOF}] */
    public Tarif {
        if (francsCfa < MIN_XOF || francsCfa > MAX_XOF) {
            throw new TarifInvalideException(MESSAGE);
        }
    }

    /**
     * Tarif d'une saisie, facultative. Une valeur entière est acceptée quelle que soit son écriture ({@code 15000},
     * {@code 15000.0} d'un {@code double} de Dart, {@code 1.5E4}) ; une valeur décimale est refusée, jamais arrondie : le
     * prestataire doit voir le prix qu'il annonce.
     *
     * @return vide si la saisie est absente (prix à discuter)
     * @throws TarifInvalideException si la saisie n'est pas entière, ou hors des bornes
     */
    public static Optional<Tarif> facultatif(BigDecimal saisie) {
        if (saisie == null) {
            return Optional.empty();
        }
        // Bornes comparées avant toute conversion : longValueExact échouerait au-delà de Long.MAX_VALUE (1E+1000000000).
        boolean entier = saisie.stripTrailingZeros().scale() <= 0;
        if (!entier || saisie.compareTo(MIN) < 0 || saisie.compareTo(MAX) > 0) {
            throw new TarifInvalideException(MESSAGE);
        }
        return Optional.of(new Tarif(saisie.longValueExact()));
    }
}

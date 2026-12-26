package com.kartier.domain.model.cohorte;

import com.kartier.domain.exception.PlageCohortesInvalideException;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Mois d'inscription dont une requête demande les cohortes (#17) : de {@code depuis} à {@code jusqua}, bornes incluses.
 *
 * <ul>
 *   <li><b>Au plus {@value #MOIS_MAX} mois</b> : la réponse et le calcul restent bornés (un calcul lit les inscrits de la
 *       plage, ADR 0006) ; deux ans suffisent à comparer une saison d'une année sur l'autre.</li>
 *   <li><b>Jamais après le mois en cours</b> (contrôlé par {@link #resoudre}) : une cohorte future n'existe pas, et la
 *       demander trahit une erreur du client (mois décalé) qu'une réponse vide masquerait.</li>
 *   <li><b>Pas avant {@code 2000-01}</b> ({@link #PREMIER_MOIS}) : Kartier n'existait pas ; la borne garde les dates
 *       envoyées à la base dans un intervalle sans ambiguïté (aucune année 0 ni avant notre ère).</li>
 * </ul>
 */
public record PlageCohortes(YearMonth depuis, YearMonth jusqua) {

    /** Nombre maximal de mois par requête. */
    public static final int MOIS_MAX = 24;

    /** Nombre de mois d'une plage par défaut : les 12 derniers, mois en cours compris. */
    public static final int MOIS_PAR_DEFAUT = 12;

    /** Premier mois accepté. */
    public static final YearMonth PREMIER_MOIS = YearMonth.of(2000, 1);

    private static final Pattern FORMAT_MOIS = Pattern.compile("\\d{4}-\\d{2}");

    public PlageCohortes {
        Objects.requireNonNull(depuis, "depuis");
        Objects.requireNonNull(jusqua, "jusqua");
        if (depuis.isAfter(jusqua)) {
            throw new PlageCohortesInvalideException("« depuis » ne peut pas suivre « jusqua »");
        }
        if (depuis.isBefore(PREMIER_MOIS)) {
            throw new PlageCohortesInvalideException("Aucune cohorte avant " + PREMIER_MOIS);
        }
        if (depuis.until(jusqua, ChronoUnit.MONTHS) + 1 > MOIS_MAX) {
            throw new PlageCohortesInvalideException("Au plus " + MOIS_MAX + " mois de cohortes par requête");
        }
    }

    /**
     * La plage d'une requête : {@code jusqua} vaut par défaut le mois en cours, {@code depuis} les {@value #MOIS_PAR_DEFAUT}
     * mois qui finissent à {@code jusqua} (jamais avant {@link #PREMIER_MOIS}).
     *
     * @param depuis      premier mois demandé, ou {@code null}
     * @param jusqua      dernier mois demandé, ou {@code null}
     * @param moisCourant mois de l'instant du calcul
     * @throws PlageCohortesInvalideException si {@code jusqua} suit le mois en cours, ou si la plage est refusée
     */
    public static PlageCohortes resoudre(YearMonth depuis, YearMonth jusqua, YearMonth moisCourant) {
        Objects.requireNonNull(moisCourant, "moisCourant");
        YearMonth fin = jusqua != null ? jusqua : moisCourant;
        if (fin.isAfter(moisCourant)) {
            throw new PlageCohortesInvalideException("« jusqua » ne peut pas dépasser le mois en cours");
        }
        YearMonth debut = depuis != null ? depuis : plusTardif(fin.minusMonths(MOIS_PAR_DEFAUT - 1L), PREMIER_MOIS);
        return new PlageCohortes(debut, fin);
    }

    /**
     * Un mois écrit exactement {@code AAAA-MM} (quatre chiffres ASCII, un tiret, deux chiffres), ou {@code null} si
     * {@code valeur} est absente.
     *
     * @param parametre nom du paramètre, repris dans le message d'erreur
     * @throws PlageCohortesInvalideException pour toute autre écriture, vide comprise ; la valeur reçue n'est pas renvoyée
     */
    public static YearMonth lireMois(String valeur, String parametre) {
        if (valeur == null) {
            return null;
        }
        if (!FORMAT_MOIS.matcher(valeur).matches()) {
            throw moisInvalide(parametre);
        }
        try {
            return YearMonth.parse(valeur);
        } catch (DateTimeException moisImpossible) {
            throw moisInvalide(parametre);
        }
    }

    private static PlageCohortesInvalideException moisInvalide(String parametre) {
        return new PlageCohortesInvalideException(
            "Mois invalide pour « " + parametre + " » : format attendu AAAA-MM (par exemple 2026-01)");
    }

    /** Premier instant des inscriptions lues (inclus) : le 1er jour de {@code depuis} à minuit. */
    public LocalDateTime debut() {
        return depuis.atDay(1).atStartOfDay();
    }

    /** Fin des inscriptions lues (exclue) : le 1er jour du mois qui suit {@code jusqua} à minuit. */
    public LocalDateTime fin() {
        return jusqua.plusMonths(1).atDay(1).atStartOfDay();
    }

    /** Les mois de la plage, du plus ancien au plus récent. */
    public List<YearMonth> mois() {
        List<YearMonth> mois = new ArrayList<>();
        for (YearMonth courant = depuis; !courant.isAfter(jusqua); courant = courant.plusMonths(1)) {
            mois.add(courant);
        }
        return List.copyOf(mois);
    }

    public int nombreDeMois() {
        return Math.toIntExact(depuis.until(jusqua, ChronoUnit.MONTHS) + 1);
    }

    private static YearMonth plusTardif(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }
}

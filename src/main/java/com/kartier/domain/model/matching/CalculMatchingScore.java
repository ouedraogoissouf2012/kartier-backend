package com.kartier.domain.model.matching;

import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Score de matching d'un service pour une recherche (#13) : fonction pure, déterministe et exacte (aucune virgule
 * flottante dans le calcul).
 *
 * <h2>Formule</h2>
 * Formule de l'issue, chaque métrique valant de 0 à 1 (1 = le plus favorable), le score en points sur 100 :
 * <pre>
 *   score = 35 × distance + 25 × trust + 20 × disponibilité + 20 × historique
 * </pre>
 * calculé en fractions exactes, puis arrondi au dixième, la moitié vers le haut (46,25 → 46,3).
 *
 * <h2>Métriques</h2>
 * <ul>
 *   <li><b>distance</b> = {@code 1 − d / R} : d la distance au quartier du prestataire, R le rayon de la recherche.
 *       1 au point de recherche, 0 au bord du rayon, linéaire entre les deux. Relative au rayon : qui élargit sa
 *       recherche accepte d'aller plus loin, chaque kilomètre pèse moins. Les deux nombres sont pris pour les décimaux
 *       publiés ({@link BigDecimal#valueOf(double)}) : 0,1 km dans 0,3 km vaut exactement 2/3. Une distance au-delà du
 *       rayon (arrondi de la base) vaut 0.</li>
 *   <li><b>trust</b> = Trust Score / 100 s'il est calculé (#6). Non calculé (prestataire sans historique suffisant) :
 *       valeur neutre {@link #TRUST_SCORE_NEUTRE 1/2}, le milieu de l'échelle — ni le 0 qui punirait un nouveau venu,
 *       ni le 1 qui le placerait devant les prestataires reconnus. Le détail la signale
 *       {@link StatutMetriqueMatching#NEUTRE}.</li>
 *   <li><b>disponibilité</b> = {@code 1 / (1 + k)}, k les demandes EN_COURS du prestataire (tous clients) : 1 s'il est
 *       libre, 1/2 avec une demande en cours, 1/3 avec deux… Les services proposés sont déjà filtrés « disponibles » :
 *       la métrique mesure la charge, qui seule distingue les candidats. Jamais 0 : un prestataire occupé reste
 *       joignable.</li>
 *   <li><b>historique</b> = {@code n / (n + 1)}, n les collaborations réussies entre le client qui cherche et ce
 *       prestataire ({@link CriteresMatching#collaborations()}) : 0 sans collaboration, 1/2 pour la première, 2/3,
 *       3/4… Personnel au client : la réputation générale est déjà dans le trust, et un nouveau venu n'est pas
 *       désavantagé face à un ancien que ce client ne connaît pas davantage.</li>
 * </ul>
 * Disponibilité et historique tendent vers leurs bornes sans les atteindre : le score maximal d'un prestataire sans
 * collaboration avec ce client est 80, et 100 n'est jamais atteint.
 */
public final class CalculMatchingScore {

    /** Valeur du trust d'un prestataire dont le Trust Score n'est pas calculé : le milieu de l'échelle. */
    public static final Proportion TRUST_SCORE_NEUTRE = Proportion.de(1, 2);

    private CalculMatchingScore() {
    }

    public static ScoreMatching calculer(CriteresMatching criteres) {
        Objects.requireNonNull(criteres, "criteres");
        Map<MetriqueMatching, Proportion> valeurs = new EnumMap<>(MetriqueMatching.class);
        valeurs.put(MetriqueMatching.DISTANCE, distance(criteres.distanceKm(), criteres.rayon()));
        valeurs.put(MetriqueMatching.TRUST_SCORE, trustScore(criteres.trustScore()));
        valeurs.put(MetriqueMatching.DISPONIBILITE, disponibilite(criteres.demandesEnCours()));
        valeurs.put(MetriqueMatching.HISTORIQUE, historique(criteres.collaborations()));

        List<ResultatMetriqueMatching> resultats = new ArrayList<>();
        Somme somme = Somme.ZERO;
        for (MetriqueMatching metrique : MetriqueMatching.values()) {
            Proportion valeur = valeurs.get(metrique);
            boolean neutre = metrique == MetriqueMatching.TRUST_SCORE
                && criteres.trustScore().statut() == StatutTrustScore.NON_CALCULE;
            resultats.add(neutre
                ? ResultatMetriqueMatching.neutre(metrique, valeur.enPourcentageAuDixieme())
                : ResultatMetriqueMatching.mesuree(metrique, valeur.enPourcentageAuDixieme()));
            somme = somme.plus(metrique.poids(), valeur);
        }
        return new ScoreMatching(somme.enPointsAuDixieme(), resultats);
    }

    /** {@code 1 − d / R}, borné à 0 au-delà du rayon. */
    public static Proportion distance(double distanceKm, RayonRecherche rayon) {
        if (!(Double.isFinite(distanceKm) && distanceKm >= 0)) {
            throw new IllegalArgumentException("Distance invalide : " + distanceKm);
        }
        BigDecimal d = BigDecimal.valueOf(distanceKm);
        BigDecimal r = BigDecimal.valueOf(rayon.km());
        if (d.compareTo(r) >= 0) {
            return Proportion.ZERO;
        }
        return Proportion.de(r.subtract(d), r);
    }

    /** Trust Score / 100, ou {@link #TRUST_SCORE_NEUTRE} s'il n'est pas calculé. */
    public static Proportion trustScore(TrustScore trustScore) {
        if (trustScore.statut() == StatutTrustScore.NON_CALCULE) {
            return TRUST_SCORE_NEUTRE;
        }
        return Proportion.de(trustScore.score(), 100);
    }

    /** {@code 1 / (1 + demandes en cours)}. */
    public static Proportion disponibilite(long demandesEnCours) {
        if (demandesEnCours < 0) {
            throw new IllegalArgumentException("Nombre de demandes en cours négatif : " + demandesEnCours);
        }
        return Proportion.de(1, Math.addExact(demandesEnCours, 1));
    }

    /** {@code n / (n + 1)} collaborations réussies. */
    public static Proportion historique(long collaborations) {
        if (collaborations < 0) {
            throw new IllegalArgumentException("Nombre de collaborations négatif : " + collaborations);
        }
        return Proportion.de(collaborations, Math.addExact(collaborations, 1));
    }

    /** Somme exacte de termes {@code poids × proportion}, en points. */
    private record Somme(BigInteger numerateur, BigInteger denominateur) {

        static final Somme ZERO = new Somme(BigInteger.ZERO, BigInteger.ONE);

        Somme plus(int poids, Proportion valeur) {
            BigInteger terme = BigInteger.valueOf(poids).multiply(valeur.numerateur());
            return new Somme(
                numerateur.multiply(valeur.denominateur()).add(terme.multiply(denominateur)),
                denominateur.multiply(valeur.denominateur()));
        }

        /** Arrondie au dixième, la moitié vers le haut (division exacte de BigDecimal). */
        BigDecimal enPointsAuDixieme() {
            return new BigDecimal(numerateur).divide(new BigDecimal(denominateur), 1, RoundingMode.HALF_UP);
        }
    }
}

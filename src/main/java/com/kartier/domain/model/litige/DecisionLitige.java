package com.kartier.domain.model.litige;

import com.kartier.domain.exception.LitigeInvalideException;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Décision d'un administrateur sur un litige (#9) : en faveur de qui, la part qui revient au prestataire, et pourquoi.
 * C'est la donnée d'entrée de l'escrow (#5), qui répartit les fonds par {@link #repartir}, et du Trust Score (métrique
 * LITIGES), qui compte la part perdue par le prestataire.
 *
 * <p>La part du prestataire est en pourcentage entier : 0 pour {@link BeneficiaireDecision#CLIENT}, 100 pour
 * {@link BeneficiaireDecision#PRESTATAIRE}, de 1 à 99 pour {@link BeneficiaireDecision#PARTAGE} (un partage où l'un
 * n'aurait rien serait une décision entière mal déclarée). Le constructeur vérifie cette cohérence, y compris pour une
 * décision relue en base ; {@link #prononcer} contrôle en plus la saisie de l'administrateur.
 */
public record DecisionLitige(BeneficiaireDecision enFaveurDe, int partPrestatairePourcent, String motivation,
                             UUID decideePar, LocalDateTime decideeLe) {

    /** Une décision se justifie : une formule de quelques mots n'est pas une motivation. */
    public static final int MOTIVATION_LONGUEUR_MIN = 20;
    public static final int MOTIVATION_LONGUEUR_MAX = 2000;

    private static final int PART_PARTAGE_MIN = 1;
    private static final int PART_PARTAGE_MAX = 99;
    private static final int CENT = 100;

    public DecisionLitige {
        Objects.requireNonNull(enFaveurDe, "enFaveurDe");
        Objects.requireNonNull(motivation, "motivation");
        Objects.requireNonNull(decideePar, "decideePar");
        Objects.requireNonNull(decideeLe, "decideeLe");
        boolean coherente = switch (enFaveurDe) {
            case CLIENT -> partPrestatairePourcent == 0;
            case PRESTATAIRE -> partPrestatairePourcent == CENT;
            case PARTAGE -> partPrestatairePourcent >= PART_PARTAGE_MIN && partPrestatairePourcent <= PART_PARTAGE_MAX;
        };
        if (!coherente) {
            throw new IllegalArgumentException("Part du prestataire " + partPrestatairePourcent + " % incohérente avec une décision " + enFaveurDe);
        }
    }

    /**
     * Décision saisie par l'administrateur {@code adminId} (vérifié par l'appelant) à l'instant {@code maintenant}.
     *
     * @param partPrestatairePourcent obligatoire pour un partage (1 à 99), interdite sinon : elle découle du bénéficiaire
     * @throws LitigeInvalideException si le bénéficiaire manque, si la part est absente, hors bornes ou superflue, ou
     *                                 si la motivation est absente, trop courte, trop longue ou contient un caractère
     *                                 de contrôle
     */
    public static DecisionLitige prononcer(BeneficiaireDecision enFaveurDe, Integer partPrestatairePourcent,
                                           String motivation, UUID adminId, LocalDateTime maintenant) {
        if (enFaveurDe == null) {
            throw new LitigeInvalideException("La décision doit désigner son bénéficiaire : CLIENT, PRESTATAIRE ou PARTAGE");
        }
        int part = partValide(enFaveurDe, partPrestatairePourcent);
        String motivationNette = Textes.valide(motivation, "La motivation de la décision", MOTIVATION_LONGUEUR_MIN,
            MOTIVATION_LONGUEUR_MAX);
        return new DecisionLitige(enFaveurDe, part, motivationNette, adminId,
            Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS));
    }

    /**
     * Répartit un montant séquestré : la part du prestataire est arrondie au franc inférieur, le reste revient au
     * client (le doute profite au payeur). La somme des deux parts vaut exactement le montant, sans débordement.
     *
     * @throws IllegalArgumentException si le montant est négatif
     */
    public Repartition repartir(long montantXof) {
        if (montantXof < 0) {
            throw new IllegalArgumentException("Montant négatif : " + montantXof);
        }
        // ⌊m × p / 100⌋ = ⌊m / 100⌋ × p + ⌊(m mod 100) × p / 100⌋ : aucun produit ne dépasse m.
        long partPrestataire = montantXof / CENT * partPrestatairePourcent
            + montantXof % CENT * partPrestatairePourcent / CENT;
        return new Repartition(partPrestataire, montantXof - partPrestataire);
    }

    private static int partValide(BeneficiaireDecision enFaveurDe, Integer saisie) {
        return switch (enFaveurDe) {
            case CLIENT, PRESTATAIRE -> {
                if (saisie != null) {
                    throw new LitigeInvalideException(
                        "La part du prestataire n'accompagne qu'une décision de partage : elle découle d'une décision " + enFaveurDe);
                }
                yield enFaveurDe == BeneficiaireDecision.CLIENT ? 0 : CENT;
            }
            case PARTAGE -> {
                if (saisie == null) {
                    throw new LitigeInvalideException("La part du prestataire est obligatoire pour un partage");
                }
                if (saisie < PART_PARTAGE_MIN || saisie > PART_PARTAGE_MAX) {
                    throw new LitigeInvalideException("Pour un partage, la part du prestataire est comprise entre "
                        + PART_PARTAGE_MIN + " et " + PART_PARTAGE_MAX + " %");
                }
                yield saisie;
            }
        };
    }
}

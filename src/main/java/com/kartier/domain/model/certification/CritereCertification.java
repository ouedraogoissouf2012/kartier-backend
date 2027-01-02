package com.kartier.domain.model.certification;

import java.time.Duration;

/**
 * Critères du badge « Artisan Certifié Kartier » (#38, ADR 0017). L'issue en nomme trois — « KYC validé, ancienneté,
 * note… » — et les seuils sont tranchés ici, une seule fois : {@link Eligibilite} les applique, le libellé les
 * annonce au prestataire, et la documentation les cite depuis ces constantes.
 *
 * <p>Ce sont des conditions pour <strong>demander</strong> le badge, pas pour l'obtenir : la décision reste celle
 * d'un administrateur, qui voit le dossier complet. Les remplir ne donne donc aucun droit au badge ; ne pas les
 * remplir ferme la demande, pour que la file d'examen ne contienne que des dossiers plausibles.
 *
 * <p>Un critère ajouté ici devient immédiatement exigé : c'est voulu. Les demandes déjà déposées ne sont pas
 * réévaluées (l'éligibilité est contrôlée au dépôt, jamais à la décision).
 */
public enum CritereCertification {

    /** La pièce d'identité du prestataire a été validée par un administrateur (#8). */
    KYC_VALIDE,

    /** Le compte existe depuis au moins {@link #ANCIENNETE_MINIMALE}. */
    ANCIENNETE,

    /** Le prestataire a reçu au moins {@value #EVALUATIONS_MINIMALES} évaluations révélées (#7). */
    EVALUATIONS,

    /** La moyenne de ces évaluations atteint {@value #NOTE_MOYENNE_MINIMALE} sur 5. */
    NOTE_MOYENNE;

    /** Ancienneté minimale du compte : un trimestre d'activité avant de prétendre au badge. */
    public static final Duration ANCIENNETE_MINIMALE = Duration.ofDays(90);

    /** Nombre minimal d'évaluations reçues et révélées : en deçà, une moyenne ne veut rien dire. */
    public static final long EVALUATIONS_MINIMALES = 10;

    /** Note moyenne minimale, sur 5. Entier : la comparaison reste exacte (voir {@link Eligibilite}). */
    public static final int NOTE_MOYENNE_MINIMALE = 4;

    /**
     * Libellé présentable au prestataire, qui cite son propre seuil : le frontend et l'application mobile affichent
     * la liste des critères manquants sans avoir à la rédiger, et un seuil modifié ne laisse pas un texte périmé.
     */
    public String libelle() {
        return switch (this) {
            case KYC_VALIDE -> "pièce d'identité validée";
            case ANCIENNETE -> "compte créé depuis au moins " + ANCIENNETE_MINIMALE.toDays() + " jours";
            case EVALUATIONS -> "au moins " + EVALUATIONS_MINIMALES + " évaluations reçues";
            case NOTE_MOYENNE -> "note moyenne d'au moins " + NOTE_MOYENNE_MINIMALE + " sur 5";
        };
    }
}

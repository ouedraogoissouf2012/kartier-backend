package com.kartier.domain.model.surge;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Surge pricing d'un quartier (#14) : la tension mesurée, la fenêtre de la mesure, la grille appliquée et la majoration
 * qui en résulte. Un <b>indicateur</b> : il ne modifie ni un devis ni un paiement (le montant payé est celui du devis
 * accepté, fixé par le prestataire, #49 et #4). Voir {@code docs/adr/0003-surge-pricing.md}.
 *
 * @param tension      demandes ouvertes et prestataires disponibles du quartier
 * @param fenetreDebut début de la fenêtre des demandes, inclus
 * @param fenetreFin   instant de lecture, fin de la fenêtre, inclus
 * @param grille       la grille appliquée
 * @param majoration   celle que la grille donne pour cette tension (vérifié à la construction)
 */
public record SurgePricing(
    TensionQuartier tension,
    LocalDateTime fenetreDebut,
    LocalDateTime fenetreFin,
    GrilleSurge grille,
    MajorationSurge majoration
) {

    public SurgePricing {
        Objects.requireNonNull(tension, "tension");
        Objects.requireNonNull(fenetreDebut, "fenetreDebut");
        Objects.requireNonNull(fenetreFin, "fenetreFin");
        Objects.requireNonNull(grille, "grille");
        Objects.requireNonNull(majoration, "majoration");
        if (!fenetreDebut.isBefore(fenetreFin)) {
            throw new IllegalArgumentException("Fenêtre vide ou inversée : " + fenetreDebut + " → " + fenetreFin);
        }
        if (!majoration.equals(grille.majorationPour(tension.demandesOuvertes(), tension.prestatairesDisponibles()))) {
            throw new IllegalArgumentException("Majoration différente de celle de la grille pour cette tension : " + majoration);
        }
    }

    /** La majoration que {@code grille} donne pour {@code tension}, mesurée sur [{@code debut}, {@code fin}]. */
    public static SurgePricing calculer(TensionQuartier tension, LocalDateTime debut, LocalDateTime fin, GrilleSurge grille) {
        Objects.requireNonNull(tension, "tension");
        Objects.requireNonNull(grille, "grille");
        return new SurgePricing(tension, debut, fin, grille,
            grille.majorationPour(tension.demandesOuvertes(), tension.prestatairesDisponibles()));
    }
}

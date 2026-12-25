package com.kartier.domain.model.trustscore;

/**
 * Litiges d'un prestataire, pour la métrique LITIGES du Trust Score (#9).
 *
 * <p>Une <em>prestation</em> compte dès que son issue au regard des litiges est connue :
 * <ul>
 *   <li>un litige y a été tranché (RESOLVED), quel que soit le statut de la demande ;</li>
 *   <li>ou la demande est terminée, son délai de signalement est écoulé, et aucun litige n'y est en cours ni tranché.</li>
 * </ul>
 * Une demande en cours sans litige tranché, ou un litige encore en cours, n'apprennent rien : ils sont exclus.
 *
 * <p>Les <em>pertes</em> sont en centièmes de litige : chaque litige tranché compte pour la part que le prestataire
 * a perdue, {@code 100 − part du prestataire en %} (100 pour une décision en faveur du client, 0 en sa faveur, 60
 * pour un partage qui lui laisse 40 %). Un litige seulement ouvert, ou retiré, ne compte jamais : un concurrent ne
 * peut pas dégrader un score en multipliant les signalements.
 *
 * @param prestations       prestations dont l'issue est connue
 * @param pertesEnCentiemes somme des parts perdues, de 0 à 100 × prestations (un litige tranché au plus par demande)
 */
public record BilanLitiges(long prestations, long pertesEnCentiemes) {

    public BilanLitiges {
        if (prestations < 0 || pertesEnCentiemes < 0) {
            throw new IllegalArgumentException("Compteur négatif : prestations " + prestations + ", pertes " + pertesEnCentiemes);
        }
        if (pertesEnCentiemes > Math.multiplyExact(prestations, 100L)) {
            throw new IllegalArgumentException("Pertes " + pertesEnCentiemes + " centièmes pour " + prestations
                + " prestation(s) : plus d'un litige perdu par prestation");
        }
    }
}

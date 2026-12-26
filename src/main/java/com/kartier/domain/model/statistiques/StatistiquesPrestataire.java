package com.kartier.domain.model.statistiques;

import com.kartier.domain.model.StatutDemande;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Statistiques d'activité d'un prestataire (#27, ADR 0008). Toutes portent sur le même ensemble : les demandes qui lui ont
 * été <b>adressées</b> ({@code prestataire_id}) et qu'il a <b>reçues pendant la fenêtre</b> ({@code created_at}, seule date
 * fiable d'une demande : {@code updated_at} est écrasé à chaque transition, #56), chacune dans son <b>statut au moment du
 * calcul</b>. N'en font jamais partie : les demandes d'un autre prestataire, celles adressées à personne, celles où il est
 * client.
 *
 * <p>Les définitions reposent sur la machine d'états de la demande (#21, {@link StatutDemande}) : seul le prestataire fait
 * passer une demande {@code OUVERTE} à {@code EN_COURS} (il l'accepte) ; {@code TERMINEE} ne suit que {@code EN_COURS} ;
 * {@code ANNULEE} ne suit que {@code OUVERTE}, par le prestataire (refus) ou par le client (retrait). Toute demande en cours ou
 * terminée a donc été acceptée ; une demande annulée ne l'a jamais été. Refus et retrait ne se distinguent pas : l'auteur
 * d'une transition n'est pas conservé (#56).
 *
 * @param fenetre                 fenêtre de réception des demandes comptées
 * @param demandesEnAttente       statut {@code OUVERTE} : sans réponse du prestataire
 * @param demandesEnCours         statut {@code EN_COURS} : acceptées, pas encore terminées
 * @param demandesTerminees       statut {@code TERMINEE}
 * @param demandesAnnulees        statut {@code ANNULEE} : refusées par le prestataire ou retirées par le client avant
 *                                acceptation, indiscernables (#56)
 * @param montantDevisAcceptesXof somme, en francs CFA, des devis au statut {@code ACCEPTE} de ces demandes, <b>sauf celles qui
 *                                ont été annulées</b>. Ce n'est pas un revenu : aucun paiement ne transite par Kartier sans
 *                                prestataire de paiement (#4), et un devis accepté peut encore être remboursé au client par la
 *                                décision d'un litige (#9). C'est le montant que les clients ont accepté de payer.
 */
public record StatistiquesPrestataire(
    FenetreStatistiques fenetre,
    long demandesEnAttente,
    long demandesEnCours,
    long demandesTerminees,
    long demandesAnnulees,
    long montantDevisAcceptesXof
) {

    private static final int CENT = 100;

    public StatistiquesPrestataire {
        Objects.requireNonNull(fenetre, "fenetre");
        if (demandesEnAttente < 0 || demandesEnCours < 0 || demandesTerminees < 0 || demandesAnnulees < 0
            || montantDevisAcceptesXof < 0) {
            throw new IllegalArgumentException("Statistiques négatives : en attente " + demandesEnAttente + ", en cours "
                + demandesEnCours + ", terminées " + demandesTerminees + ", annulées " + demandesAnnulees + ", montant "
                + montantDevisAcceptesXof);
        }
        // Les totaux dérivés doivent tenir dans un long : refusés ici plutôt que faux à la lecture.
        Math.addExact(Math.addExact(demandesEnAttente, Math.addExact(demandesEnCours, demandesTerminees)), demandesAnnulees);
    }

    /**
     * Statistiques de la fenêtre à partir du relevé de ses demandes par statut ; un statut absent du relevé n'a aucune demande.
     *
     * @throws IllegalArgumentException si un statut apparaît deux fois dans le relevé
     * @throws ArithmeticException      si un total dépasse la capacité d'un {@code long}
     */
    public static StatistiquesPrestataire calculer(FenetreStatistiques fenetre, List<DemandesParStatut> releve) {
        Objects.requireNonNull(fenetre, "fenetre");
        Objects.requireNonNull(releve, "releve");
        Set<StatutDemande> vus = EnumSet.noneOf(StatutDemande.class);
        long enAttente = 0;
        long enCours = 0;
        long terminees = 0;
        long annulees = 0;
        long montant = 0;
        for (DemandesParStatut ligne : releve) {
            if (!vus.add(ligne.statut())) {
                throw new IllegalArgumentException("Statut " + ligne.statut() + " présent deux fois dans le relevé");
            }
            switch (ligne.statut()) {
                case OUVERTE -> enAttente = ligne.demandes();
                case EN_COURS -> enCours = ligne.demandes();
                case TERMINEE -> terminees = ligne.demandes();
                case ANNULEE -> annulees = ligne.demandes();
            }
            if (compteDansLeMontant(ligne.statut())) {
                montant = Math.addExact(montant, ligne.montantDevisAcceptesXof());
            }
        }
        return new StatistiquesPrestataire(fenetre, enAttente, enCours, terminees, annulees, montant);
    }

    /**
     * Un devis accepté compte tant que sa demande n'est pas annulée : une demande annulée après l'accord sur le prix
     * (retrait du client, refus du prestataire) ne sera jamais réalisée ; son séquestre est annulé ou remboursé (ADR 0005).
     */
    private static boolean compteDansLeMontant(StatutDemande statut) {
        return switch (statut) {
            case OUVERTE, EN_COURS, TERMINEE -> true;
            case ANNULEE -> false;
        };
    }

    /** Toutes les demandes reçues pendant la fenêtre, quel que soit leur statut. */
    public long totalDemandes() {
        return Math.addExact(Math.addExact(demandesEnAttente, demandesAcceptees()), demandesAnnulees);
    }

    /** Demandes acceptées par le prestataire : en cours ou terminées. */
    public long demandesAcceptees() {
        return Math.addExact(demandesEnCours, demandesTerminees);
    }

    /**
     * Part des demandes acceptées parmi celles qui ont reçu une issue (acceptées ou annulées), en pourcentage entier
     * <b>arrondi vers le bas</b> : le taux affiché ne dépasse jamais le taux exact, et ne vaut 100 que si aucune demande n'a
     * été annulée. Les demandes en attente n'y entrent pas : elles n'ont pas encore de réponse. Vide si aucune demande n'a
     * d'issue : un nouveau prestataire n'a pas un taux de 0 %, il n'en a pas.
     *
     * <p>Tant que #56 ne distingue pas le refus du prestataire du retrait du client, les annulées comptent toutes : ce taux
     * est une <b>borne basse</b> du taux de réponses positives du prestataire.
     */
    public OptionalInt tauxAcceptation() {
        long acceptees = demandesAcceptees();
        long avecIssue = Math.addExact(acceptees, demandesAnnulees);
        if (avecIssue == 0) {
            return OptionalInt.empty();
        }
        return OptionalInt.of((int) (Math.multiplyExact(acceptees, CENT) / avecIssue));
    }
}

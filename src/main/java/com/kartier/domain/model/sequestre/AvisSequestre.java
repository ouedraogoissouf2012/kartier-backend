package com.kartier.domain.model.sequestre;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.FrancsCfa;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.litige.Repartition;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Avis aux parties d'un séquestre (#5), communs à tous les use cases qui le font changer : chacune apprend ce que le
 * mouvement change pour elle. Tant que le prestataire de paiement n'a rien exécuté, les messages parlent au futur
 * (« Kartier vous versera ») : aucun ne prétend qu'un argent a déjà bougé.
 */
public final class AvisSequestre {

    private AvisSequestre() {
    }

    /**
     * Paiement reçu : le client sait son argent conservé, le prestataire sait qu'il sera payé après la prestation.
     *
     * @throws IllegalArgumentException si le séquestre ne détient pas de fonds, ou n'est pas celui de la demande
     */
    public static List<Notification> apresEncaissement(Sequestre detenu, Demande demande) {
        exigerSaDemande(detenu, demande);
        if (detenu.getStatut() != StatutSequestre.HELD) {
            throw new IllegalArgumentException("Avis d'encaissement d'un séquestre " + detenu.getStatut());
        }
        String montant = FrancsCfa.libelle(detenu.getMontantXof());
        String titre = demande.getTitre();
        return List.of(
            new Notification(detenu.getClientId(), "Paiement reçu", "Votre paiement de " + montant + " pour « " + titre
                + " » est reçu. Kartier le conserve jusqu'à la fin de la prestation."),
            new Notification(detenu.getPrestataireId(), "Paiement sécurisé", "Le client a payé " + montant + " pour « "
                + titre + " ». Kartier vous les versera une fois la prestation terminée."));
    }

    /**
     * Séquestre clos : la part de chacun, et pourquoi. Aucun avis pour une annulation avant paiement (aucun fonds), ni au
     * client qui vient lui-même de libérer les fonds.
     *
     * @throws IllegalArgumentException si le séquestre n'est pas clos, ou n'est pas celui de la demande
     */
    public static List<Notification> apresCloture(Sequestre clos, Demande demande) {
        exigerSaDemande(clos, demande);
        switch (clos.getStatut()) {
            case CANCELLED -> {
                return List.of();
            }
            case RELEASED, REFUNDED, SPLIT -> { }
            case PENDING, HELD -> throw new IllegalArgumentException("Avis de clôture d'un séquestre " + clos.getStatut());
        }
        Repartition repartition = clos.getRepartition().orElseThrow();
        String raison = raison(clos.getMotifCloture());
        String titre = demande.getTitre();
        String montant = FrancsCfa.libelle(clos.getMontantXof());
        List<Notification> avis = new ArrayList<>();
        if (repartition.partClientXof() > 0) {
            avis.add(new Notification(clos.getClientId(), "Remboursement", "Kartier vous remboursera "
                + FrancsCfa.libelle(repartition.partClientXof()) + " pour la demande « " + titre + " » : " + raison + "."));
        } else if (clos.getMotifCloture() != MotifCloture.CONFIRMATION_CLIENT) {
            avis.add(new Notification(clos.getClientId(), "Paiement libéré", "Les " + montant + " de la demande « " + titre
                + " » sont libérés au prestataire : " + raison + "."));
        }
        if (repartition.partPrestataireXof() > 0) {
            avis.add(new Notification(clos.getPrestataireId(), "Fonds libérés", "Kartier vous versera "
                + FrancsCfa.libelle(repartition.partPrestataireXof()) + " pour la demande « " + titre + " » : " + raison + "."));
        } else {
            avis.add(new Notification(clos.getPrestataireId(), "Fonds rendus au client", "Les " + montant + " de la demande « "
                + titre + " » sont remboursés au client : " + raison + "."));
        }
        return List.copyOf(avis);
    }

    private static String raison(MotifCloture motif) {
        return switch (motif) {
            case CONFIRMATION_CLIENT -> "le client a confirmé la prestation";
            case LIBERATION_AUTOMATIQUE -> "le délai de signalement est écoulé sans litige";
            case DECISION_LITIGE -> "décision du litige";
            case DEMANDE_ANNULEE -> "la demande a été annulée";
        };
    }

    private static void exigerSaDemande(Sequestre sequestre, Demande demande) {
        if (!Objects.equals(sequestre.getDemandeId(), demande.getId())) {
            throw new IllegalArgumentException("La demande " + demande.getId() + " n'est pas celle du séquestre " + sequestre.getId());
        }
    }
}

package com.kartier.domain.model.litige;

import com.kartier.domain.model.ParticipantDemande;

import java.util.Set;

/**
 * Motif d'un litige (#9). Chaque motif n'est invocable que par la partie qui peut s'en plaindre : un client ne
 * réclame pas un paiement, un prestataire ne conteste pas sa propre prestation. Les données restent ainsi
 * exploitables par les administrateurs.
 */
public enum MotifLitige {
    /** Le prestataire n'a pas réalisé la prestation. */
    PRESTATION_NON_REALISEE("prestation non réalisée", ParticipantDemande.CLIENT),
    /** Prestation mal faite, ou différente de ce qui était convenu (devis). */
    PRESTATION_NON_CONFORME("prestation non conforme", ParticipantDemande.CLIENT),
    /** Le client n'a pas payé ce qui était convenu. */
    NON_PAIEMENT("non-paiement", ParticipantDemande.PRESTATAIRE),
    /** Rendez-vous manqué ou très en retard, de part ou d'autre. */
    RETARD_OU_ABSENCE("retard ou absence", ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE),
    /** Désaccord sur le montant dû. */
    DESACCORD_SUR_LE_PRIX("désaccord sur le prix", ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE),
    /** Comportement inapproprié. */
    COMPORTEMENT("comportement", ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE),
    /** Tout autre motif, à préciser dans la description. */
    AUTRE("autre motif", ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE);

    private final String libelle;
    private final Set<ParticipantDemande> parties;

    MotifLitige(String libelle, ParticipantDemande... parties) {
        this.libelle = libelle;
        this.parties = Set.of(parties);
    }

    /** {@code true} si une partie de ce rôle peut invoquer ce motif. */
    public boolean ouvrablePar(ParticipantDemande role) {
        return role != null && parties.contains(role);
    }

    /** Libellé lisible, pour les messages et les notifications. */
    public String libelle() {
        return libelle;
    }
}

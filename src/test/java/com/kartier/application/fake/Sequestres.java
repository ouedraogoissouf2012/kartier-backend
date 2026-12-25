package com.kartier.application.fake;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutReglement;
import com.kartier.domain.model.sequestre.StatutSequestre;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Données de test des séquestres (#5) : un séquestre complet à chaque étape (une nouvelle instance par appel),
 * reconstitué par le builder, sans passer par les règles du domaine.
 */
public final class Sequestres {

    /** Montant du devis accepté : 25 000 FCFA. */
    public static final long MONTANT = 25_000;
    public static final String REFERENCE_ENCAISSEMENT = "FLW-ENC-0001";
    public static final String REFERENCE_REGLEMENT = "FLW-REG-0001";

    private Sequestres() {
    }

    /** Séquestre PENDING de {@code demande}, ouvert à {@code creeLe} sur le devis {@code devisId}. */
    public static Sequestre enAttente(UUID id, Demande demande, UUID devisId, LocalDateTime creeLe) {
        return Sequestre.builder()
            .id(id)
            .demandeId(demande.getId())
            .devisId(devisId)
            .clientId(demande.getClientId())
            .prestataireId(demande.getPrestataireId())
            .montantXof(MONTANT)
            .statut(StatutSequestre.PENDING)
            .creeLe(creeLe)
            .build();
    }

    /** Le même séquestre, payé à {@code encaisseLe} (HELD). */
    public static Sequestre detenu(Sequestre enAttente, LocalDateTime encaisseLe) {
        return enAttente.toBuilder()
            .statut(StatutSequestre.HELD)
            .referenceEncaissement(REFERENCE_ENCAISSEMENT)
            .encaisseLe(encaisseLe)
            .build();
    }

    /** Le même séquestre, annulé avant tout paiement à {@code annuleLe} (CANCELLED). */
    public static Sequestre annule(Sequestre enAttente, LocalDateTime annuleLe) {
        return enAttente.toBuilder()
            .statut(StatutSequestre.CANCELLED)
            .motifCloture(MotifCloture.DEMANDE_ANNULEE)
            .closLe(annuleLe)
            .build();
    }

    /** Le même séquestre, réglé selon {@code repartition} à {@code closLe}, règlement à transmettre. */
    public static Sequestre regle(Sequestre detenu, Repartition repartition, MotifCloture motif, UUID litigeId,
                                  LocalDateTime closLe) {
        return detenu.toBuilder()
            .statut(StatutSequestre.pour(repartition))
            .motifCloture(motif)
            .closLe(closLe)
            .repartition(repartition)
            .litigeId(litigeId)
            .reglement(StatutReglement.A_TRANSMETTRE)
            .build();
    }

    /** Le même séquestre réglé, son règlement transmis au prestataire de paiement à {@code transmisLe}. */
    public static Sequestre transmis(Sequestre regle, LocalDateTime transmisLe) {
        return regle.toBuilder()
            .reglement(StatutReglement.TRANSMIS)
            .referenceReglement(REFERENCE_REGLEMENT)
            .reglementTransmisLe(transmisLe)
            .build();
    }
}

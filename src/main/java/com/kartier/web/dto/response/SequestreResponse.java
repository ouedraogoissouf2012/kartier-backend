package com.kartier.web.dto.response;

import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutReglement;
import com.kartier.domain.model.sequestre.StatutSequestre;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Séquestre d'une demande (#5), pour son client ou son prestataire. {@code statut} : PENDING (aucun fonds reçu, paiement
 * attendu), HELD (fonds détenus par Kartier), RELEASED, REFUNDED, SPLIT (fonds attribués), CANCELLED (demande annulée
 * avant tout paiement). {@code reglement} : {@code null} tant que les fonds ne sont pas attribués, puis A_TRANSMETTRE ou
 * TRANSMIS (ordre accepté par le prestataire de paiement : ce n'est pas la preuve que l'argent est arrivé).
 * {@code etatLitige} : ce que les litiges imposent aux fonds (LIBRE, BLOQUE, DECISION_A_APPLIQUER).
 * {@code liberationAutomatiqueLe} : date de libération au prestataire si rien ne change, {@code null} si aucune n'est
 * prévue. Les références du prestataire de paiement ne sont pas exposées.
 */
public record SequestreResponse(
    UUID id,
    UUID demandeId,
    UUID devisId,
    long montantXof,
    StatutSequestre statut,
    LocalDateTime creeLe,
    LocalDateTime encaisseLe,
    MotifCloture motifCloture,
    LocalDateTime closLe,
    Long partPrestataireXof,
    Long partClientXof,
    StatutReglement reglement,
    LocalDateTime reglementTransmisLe,
    EtatFondsLitige etatLitige,
    LocalDateTime liberationAutomatiqueLe
) {
    public static SequestreResponse from(EtatSequestre etat) {
        Sequestre s = etat.sequestre();
        Repartition repartition = s.getRepartition().orElse(null);
        return new SequestreResponse(
            s.getId(),
            s.getDemandeId(),
            s.getDevisId(),
            s.getMontantXof(),
            s.getStatut(),
            s.getCreeLe(),
            s.getEncaisseLe(),
            s.getMotifCloture(),
            s.getClosLe(),
            repartition == null ? null : repartition.partPrestataireXof(),
            repartition == null ? null : repartition.partClientXof(),
            s.getReglement(),
            s.getReglementTransmisLe(),
            etat.etatLitige(),
            etat.liberationAutomatiqueLe());
    }
}

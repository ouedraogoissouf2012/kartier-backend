package com.kartier.application.fake;

import com.kartier.application.port.out.LoadBilanLitigesPort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.trustscore.BilanLitiges;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Bilan des litiges calculé sur les stores en mémoire (substitut LSP de {@code BilanLitigesPersistenceAdapter}), avec
 * les mêmes définitions que sa requête SQL, vérifiée sur PostgreSQL par {@code BilanLitigesPersistenceAdapterIT}.
 */
public class InMemoryBilanLitiges implements LoadBilanLitigesPort {

    private final InMemoryDemandeStore demandes;
    private final InMemoryLitigeStore litiges;

    public InMemoryBilanLitiges(InMemoryDemandeStore demandes, InMemoryLitigeStore litiges) {
        this.demandes = demandes;
        this.litiges = litiges;
    }

    @Override
    public BilanLitiges loadPourPrestataire(UUID prestataireId, LocalDateTime clotureAuPlusTard) {
        long prestations = 0;
        long pertes = 0;
        for (Demande demande : demandes.findByPrestataireId(prestataireId)) {
            Optional<Litige> occupant = litiges.findByDemandeId(demande.getId()).stream()
                .filter(l -> l.getStatut().occupeLaDemande())
                .findFirst();
            if (occupant.isPresent() && occupant.get().getStatut() == StatutLitige.RESOLVED) {
                prestations++;
                pertes += 100 - occupant.get().getDecision().orElseThrow().partPrestatairePourcent();
            } else if (occupant.isEmpty() && demande.getStatut() == StatutDemande.TERMINEE
                && !demande.getUpdatedAt().isAfter(clotureAuPlusTard)) {
                prestations++;
            }
        }
        return new BilanLitiges(prestations, pertes);
    }
}

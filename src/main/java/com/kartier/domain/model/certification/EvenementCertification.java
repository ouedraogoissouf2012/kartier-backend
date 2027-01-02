package com.kartier.domain.model.certification;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Une ligne de l'historique d'un dossier de certification (#38) : l'état atteint, par qui et quand, avec le motif
 * s'il y en a un. L'historique est en ajout seul — une décision ne se corrige pas, elle se complète — et porte aussi
 * les demandes du prestataire : sans elles, la suite des décisions administratives serait illisible (on verrait un
 * refus puis un autre refus, sans la demande qui sépare les deux).
 *
 * <p>Projection d'un état du dossier ({@link Certification#evenementCourant()}), et non un second modèle : il n'y a
 * donc aucun moyen de journaliser une décision qui n'a pas eu lieu.
 *
 * @param prestataireId prestataire dont le dossier a changé d'état
 * @param statut        état atteint ; jamais {@code NON_DEMANDEE}, qui n'est l'aboutissement d'aucune action
 * @param auteurId      le prestataire lui-même pour une demande, l'administrateur pour une prise en revue ou une décision
 * @param motif         motif du refus, ou {@code null} pour tout autre état
 * @param survenuLe     instant de l'action, celui que porte le dossier
 */
public record EvenementCertification(UUID prestataireId, StatutCertification statut, UUID auteurId,
                                     String motif, LocalDateTime survenuLe) {

    public EvenementCertification {
        Objects.requireNonNull(prestataireId, "prestataireId");
        Objects.requireNonNull(statut, "statut");
        Objects.requireNonNull(auteurId, "auteurId");
        Objects.requireNonNull(survenuLe, "survenuLe");
        if (statut == StatutCertification.NON_DEMANDEE) {
            throw new IllegalArgumentException("NON_DEMANDEE n'est l'aboutissement d'aucune action : rien à journaliser");
        }
    }
}

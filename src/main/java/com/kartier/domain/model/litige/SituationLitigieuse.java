package com.kartier.domain.model.litige;

import com.kartier.domain.model.Demande;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Point d'appui de l'escrow (#5) : ce que les litiges d'une demande imposent à ses fonds séquestrés (#9).
 *
 * <h2>Règle</h2>
 * <ul>
 *   <li>{@link EtatFondsLitige#BLOQUE} tant qu'un litige est en cours : OPEN, MEDIATION <b>et ARBITRATION</b>. L'issue
 *       (#9) ne cite que OPEN et MEDIATION ; libérer les fonds pendant l'arbitrage rendrait la décision de
 *       l'administrateur inexécutable, d'où cette règle plus stricte ;</li>
 *   <li>{@link EtatFondsLitige#DECISION_A_APPLIQUER} si un litige est tranché : les fonds suivent
 *       {@link DecisionLitige#repartir}, et jamais la libération ordinaire (une décision en faveur du client est un
 *       remboursement) ;</li>
 *   <li>{@link EtatFondsLitige#LIBRE} sinon (aucun litige, ou seulement des litiges retirés).</li>
 * </ul>
 *
 * <h2>Usage attendu de l'escrow (#5)</h2>
 * Dans la transaction qui libère ou rembourse :
 * <ol>
 *   <li>verrouiller la demande ({@code LockDemandePort#chargerEtVerrouiller}) : l'ouverture d'un litige prend le même
 *       verrou, si bien qu'aucun litige ne peut s'ouvrir entre la lecture ci-dessous et le mouvement de fonds ;</li>
 *   <li>lire ses litiges ({@code LoadLitigePort#findByDemandeId}) et construire la situation par {@link #de} ;</li>
 *   <li>{@code switch} exhaustif sur {@link #etat()} ; ne libérer automatiquement qu'après
 *       {@link #finDuDelaiDeSignalement()}, faute de quoi un litige ouvert ensuite n'aurait plus rien à bloquer.</li>
 * </ol>
 * Ce n'est pas un use case : un use case de #5 ne peut pas en appeler un autre (règle ArchUnit), il compose ce
 * calcul pur avec ses propres ports.
 */
public final class SituationLitigieuse {

    private final UUID demandeId;
    private final EtatFondsLitige etat;
    private final Litige litige;
    private final LocalDateTime finDuDelaiDeSignalement;

    private SituationLitigieuse(UUID demandeId, EtatFondsLitige etat, Litige litige, LocalDateTime finDuDelaiDeSignalement) {
        this.demandeId = demandeId;
        this.etat = etat;
        this.litige = litige;
        this.finDuDelaiDeSignalement = finDuDelaiDeSignalement;
    }

    /**
     * @param litigesDeLaDemande tous les litiges de la demande, retirés compris
     * @throws IllegalArgumentException si un litige appartient à une autre demande
     * @throws IllegalStateException    si deux litiges non retirés coexistent (la base l'interdit)
     */
    public static SituationLitigieuse de(Demande demande, List<Litige> litigesDeLaDemande) {
        Objects.requireNonNull(demande, "demande");
        Litige determinant = null;
        for (Litige candidat : litigesDeLaDemande) {
            if (!Objects.equals(candidat.getDemandeId(), demande.getId())) {
                throw new IllegalArgumentException("Litige " + candidat.getId() + " d'une autre demande que " + demande.getId());
            }
            if (candidat.getStatut().occupeLaDemande()) {
                if (determinant != null) {
                    throw new IllegalStateException("Deux litiges non retirés sur la demande " + demande.getId());
                }
                determinant = candidat;
            }
        }
        return new SituationLitigieuse(demande.getId(), etatDe(determinant), determinant,
            Litige.finDuDelaiDeSignalement(demande).orElse(null));
    }

    private static EtatFondsLitige etatDe(Litige determinant) {
        if (determinant == null) {
            return EtatFondsLitige.LIBRE;
        }
        return switch (determinant.getStatut()) {
            case OPEN, MEDIATION, ARBITRATION -> EtatFondsLitige.BLOQUE;
            case RESOLVED -> EtatFondsLitige.DECISION_A_APPLIQUER;
            case CLOSED -> throw new IllegalStateException("Un litige retiré n'occupe pas la demande");
        };
    }

    public UUID demandeId() {
        return demandeId;
    }

    public EtatFondsLitige etat() {
        return etat;
    }

    /** Critère de l'issue : un litige en cours interdit toute libération et tout remboursement. */
    public boolean fondsBloques() {
        return etat == EtatFondsLitige.BLOQUE;
    }

    /** Le litige qui occupe la demande (en cours ou tranché) ; vide si les fonds sont libres. */
    public Optional<Litige> litige() {
        return Optional.ofNullable(litige);
    }

    /** La décision à appliquer, si un litige est tranché. */
    public Optional<DecisionLitige> decision() {
        return litige().flatMap(Litige::getDecision);
    }

    /** Fin (exclue) du délai d'ouverture d'un litige, si la demande est terminée. */
    public Optional<LocalDateTime> finDuDelaiDeSignalement() {
        return Optional.ofNullable(finDuDelaiDeSignalement);
    }
}

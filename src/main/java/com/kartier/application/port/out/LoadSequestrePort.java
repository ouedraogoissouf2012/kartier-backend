package com.kartier.application.port.out;

import com.kartier.domain.model.sequestre.Sequestre;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lecture des séquestres (#5). */
public interface LoadSequestrePort {

    Optional<Sequestre> findById(UUID id);

    /** Le séquestre de la demande : au plus un, garanti par la base (un seul devis accepté par demande, #49). */
    Optional<Sequestre> findByDemandeId(UUID demandeId);

    /**
     * La demande d'un séquestre, sans charger le séquestre lui-même : l'appelant verrouille la demande avant de lire le
     * séquestre, pour le lire tel que l'a laissé la dernière opération concurrente.
     */
    Optional<UUID> findDemandeIdDe(UUID sequestreId);

    /**
     * Présélection des séquestres que la tâche planifiée doit faire changer, le plus ancien d'abord, au plus
     * {@code limite} : en attente de paiement sur une demande annulée ; fonds détenus avec un litige tranché ; fonds
     * détenus sans litige en cours sur une demande annulée, ou terminée au plus tard à {@code clotureAuPlusTard}.
     * Chacun de ces cas fait changer le séquestre ({@code Sequestre#regulariser}, qui reste seul juge) : un lot n'est
     * jamais occupé par des séquestres sur lesquels il n'y a rien à faire, ceux qui suivent ne sont pas affamés.
     */
    List<UUID> findIdsARegulariser(LocalDateTime clotureAuPlusTard, int limite);

    /** Séquestres réglés dont l'ordre de règlement attend d'être transmis, le plus anciennement réglé d'abord. */
    List<UUID> findIdsReglementATransmettre(int limite);
}

package com.kartier.application.service;

import com.kartier.application.port.in.ComputeSurgePricingUseCase;
import com.kartier.application.port.out.LoadTensionQuartierPort;
import com.kartier.domain.exception.QuartierIntrouvableException;
import com.kartier.domain.model.surge.GrilleSurge;
import com.kartier.domain.model.surge.SurgePricing;
import com.kartier.domain.model.surge.TensionQuartier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Surge pricing d'un quartier (#14) : mesure l'offre et la demande sur la fenêtre de {@link TensionQuartier#FENETRE}
 * qui finit à l'instant de l'horloge injectée, puis applique {@link GrilleSurge#REFERENCE}.
 *
 * <p>L'instant de lecture est tronqué à la microseconde, précision des dates en base : les bornes de la fenêtre y sont
 * représentables telles quelles, sans arrondi du pilote. Rien n'est stocké : une requête d'agrégation par lecture
 * ({@link LoadTensionQuartierPort}), pour un indicateur toujours à jour. Aucun devis ni paiement n'est modifié.
 */
@Service
@Transactional(readOnly = true)
public class ComputeSurgePricingService implements ComputeSurgePricingUseCase {

    private final LoadTensionQuartierPort loadTensionQuartierPort;
    private final Clock horloge;

    public ComputeSurgePricingService(LoadTensionQuartierPort loadTensionQuartierPort, Clock horloge) {
        this.loadTensionQuartierPort = loadTensionQuartierPort;
        this.horloge = horloge;
    }

    @Override
    public SurgePricing execute(UUID quartierId) {
        Objects.requireNonNull(quartierId, "quartierId");
        LocalDateTime fin = LocalDateTime.now(horloge).truncatedTo(ChronoUnit.MICROS);
        LocalDateTime debut = fin.minus(TensionQuartier.FENETRE);
        TensionQuartier tension = loadTensionQuartierPort.loadPour(quartierId, debut, fin)
            .orElseThrow(() -> new QuartierIntrouvableException(quartierId));
        return SurgePricing.calculer(tension, debut, fin, GrilleSurge.REFERENCE);
    }
}

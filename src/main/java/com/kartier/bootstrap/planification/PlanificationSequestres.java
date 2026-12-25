package com.kartier.bootstrap.planification;

import com.kartier.application.port.in.ListerReglementsATransmettreUseCase;
import com.kartier.application.port.in.ListerSequestresARegulariserUseCase;
import com.kartier.application.port.in.RegulariserSequestreUseCase;
import com.kartier.application.port.in.TransmettreReglementUseCase;
import com.kartier.domain.exception.ConflitSequestreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Tâches planifiées du séquestre (#5), intervalle et délai initial : {@code kartier.sequestre.*}
 * ({@code docs/configuration.md}).
 * <ul>
 *   <li>{@link #regulariser()} : libération automatique, remboursement, décision d'un litige, annulation ; chaque
 *       séquestre dans sa propre transaction, sous le verrou de sa demande ;</li>
 *   <li>{@link #transmettreReglements()} : transmission des ordres de règlement au prestataire de paiement (#4) ; arrêt au
 *       premier refus « indisponible », repris au passage suivant.</li>
 * </ul>
 * Idempotentes et sûres à plusieurs instances : un séquestre modifié entre-temps par une autre instance (ou par le
 * client) donne un conflit, journalisé sans gravité. Une erreur sur un séquestre est journalisée et n'empêche pas de
 * traiter les suivants.
 */
@Component
public class PlanificationSequestres {

    private static final Logger LOG = LoggerFactory.getLogger(PlanificationSequestres.class);

    private final ListerSequestresARegulariserUseCase listerSequestresARegulariser;
    private final RegulariserSequestreUseCase regulariserSequestre;
    private final ListerReglementsATransmettreUseCase listerReglementsATransmettre;
    private final TransmettreReglementUseCase transmettreReglement;

    public PlanificationSequestres(ListerSequestresARegulariserUseCase listerSequestresARegulariser,
                                   RegulariserSequestreUseCase regulariserSequestre,
                                   ListerReglementsATransmettreUseCase listerReglementsATransmettre,
                                   TransmettreReglementUseCase transmettreReglement) {
        this.listerSequestresARegulariser = listerSequestresARegulariser;
        this.regulariserSequestre = regulariserSequestre;
        this.listerReglementsATransmettre = listerReglementsATransmettre;
        this.transmettreReglement = transmettreReglement;
    }

    @Scheduled(initialDelayString = "${kartier.sequestre.delai-initial}",
               fixedDelayString = "${kartier.sequestre.intervalle}")
    public void regulariser() {
        int regularises = 0;
        int echecs = 0;
        for (UUID sequestre : listerSequestresARegulariser.execute()) {
            try {
                if (regulariserSequestre.execute(sequestre).isPresent()) {
                    regularises++;
                }
            } catch (ConflitSequestreException concurrence) {
                LOG.info("Séquestre {} modifié entre-temps, laissé en l'état : {}", sequestre, concurrence.getMessage());
            } catch (RuntimeException erreur) {
                echecs++;
                LOG.error("Séquestre {} : régularisation impossible", sequestre, erreur);
            }
        }
        if (regularises > 0 || echecs > 0) {
            LOG.info("Séquestres : {} régularisé(s), {} en échec", regularises, echecs);
        }
    }

    @Scheduled(initialDelayString = "${kartier.sequestre.delai-initial}",
               fixedDelayString = "${kartier.sequestre.intervalle}")
    public void transmettreReglements() {
        List<UUID> aTransmettre = listerReglementsATransmettre.execute();
        int transmis = 0;
        for (int rang = 0; rang < aTransmettre.size(); rang++) {
            UUID sequestre = aTransmettre.get(rang);
            try {
                TransmettreReglementUseCase.Resultat resultat = transmettreReglement.execute(sequestre);
                switch (resultat.issue()) {
                    case TRANSMIS -> transmis++;
                    case DEJA_TRANSMIS -> { }
                    case INDISPONIBLE -> {
                        LOG.warn("Séquestres : {} ordre(s) de règlement en attente, non transmis : {}",
                            aTransmettre.size() - rang, resultat.detail());
                        return;
                    }
                }
            } catch (ConflitSequestreException concurrence) {
                LOG.info("Règlement du séquestre {} noté entre-temps par une autre instance : {}", sequestre, concurrence.getMessage());
            } catch (RuntimeException erreur) {
                LOG.error("Séquestre {} : transmission du règlement impossible", sequestre, erreur);
            }
        }
        if (transmis > 0) {
            LOG.info("Séquestres : {} ordre(s) de règlement transmis", transmis);
        }
    }
}

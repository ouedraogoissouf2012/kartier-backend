package com.kartier.domain.model.matching;

import com.kartier.domain.model.ServiceOffert;

import java.util.Objects;

/**
 * Un service trouvé par une recherche, avec les critères qui le notent et son score de matching (#13). Le score est
 * toujours celui de {@link CalculMatchingScore} sur ces critères, et la distance publiée du service est celle notée :
 * l'objet ne peut pas exister incohérent.
 */
public final class ServiceClasse {

    private final ServiceOffert service;
    private final CriteresMatching criteres;
    private final ScoreMatching score;

    private ServiceClasse(ServiceOffert service, CriteresMatching criteres, ScoreMatching score) {
        this.service = service;
        this.criteres = criteres;
        this.score = score;
    }

    /**
     * @throws IllegalArgumentException si le service n'a pas d'identifiant (il départage les égalités), ou si sa
     *                                  distance publiée n'est pas celle des critères
     */
    public static ServiceClasse noter(ServiceOffert service, CriteresMatching criteres) {
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(criteres, "criteres");
        if (service.getId() == null) {
            throw new IllegalArgumentException("Un service classé a un identifiant");
        }
        if (!Objects.equals(service.getDistanceKm(), criteres.distanceKm())) {
            throw new IllegalArgumentException("Distance publiée " + service.getDistanceKm()
                + " différente de la distance notée " + criteres.distanceKm());
        }
        return new ServiceClasse(service, criteres, CalculMatchingScore.calculer(criteres));
    }

    public ServiceOffert service() {
        return service;
    }

    public CriteresMatching criteres() {
        return criteres;
    }

    public ScoreMatching score() {
        return score;
    }
}

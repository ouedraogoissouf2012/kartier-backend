package com.kartier.domain.model.certification;

import java.util.Objects;

/**
 * Ce qu'un prestataire voit de son badge (#38) : l'état de son dossier et, critère par critère, son éligibilité.
 * Les deux ensemble, parce que l'un sans l'autre ne renseigne pas : un dossier « sans demande » n'explique pas
 * pourquoi, et une liste de critères manquants n'apprend rien à un prestataire déjà certifié.
 *
 * @param certification dossier du prestataire, {@code NON_DEMANDEE} s'il n'a jamais demandé le badge
 * @param eligibilite   critères remplis à l'instant de la lecture
 */
public record SituationCertification(Certification certification, Eligibilite eligibilite) {

    public SituationCertification {
        Objects.requireNonNull(certification, "certification");
        Objects.requireNonNull(eligibilite, "eligibilite");
    }

    /**
     * Le prestataire peut déposer une demande maintenant : son dossier le permet et tous les critères sont remplis.
     * Le client en fait l'état actif ou non de son bouton, sans rejouer les règles.
     */
    public boolean peutDemander() {
        return certification.getStatut().permetDemande()
            && certification.prochaineDemandePossibleLe().isEmpty()
            && eligibilite.complete();
    }
}

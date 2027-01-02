package com.kartier.domain.model.certification;

import java.util.List;
import java.util.Objects;

/**
 * Ce qu'un administrateur voit d'un dossier de badge (#38) : son état courant et l'historique complet des actions,
 * de la plus ancienne à la plus récente. L'historique est le critère « historique des décisions admin » de l'issue :
 * il dit qui a décidé quoi, quand et pourquoi, y compris pour les demandes qu'un refus précédent séparait.
 *
 * @param certification état courant du dossier
 * @param historique    actions survenues, de la plus ancienne à la plus récente ; copié
 */
public record DossierCertification(Certification certification, List<EvenementCertification> historique) {

    public DossierCertification {
        Objects.requireNonNull(certification, "certification");
        historique = List.copyOf(historique);
    }
}

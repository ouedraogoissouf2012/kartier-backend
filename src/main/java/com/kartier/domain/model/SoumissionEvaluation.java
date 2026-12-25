package com.kartier.domain.model;

import java.util.Objects;
import java.util.Optional;

/**
 * Effet d'une note acceptée par {@link RevueDemande#soumettre} : la nouvelle évaluation à enregistrer et, si elle
 * est la seconde de la demande, l'évaluation de l'autre partie, révélée au même instant.
 *
 * @param nouvelle      évaluation à enregistrer (sans identifiant)
 * @param autreRevelee  évaluation déjà enregistrée de l'autre partie, avec sa nouvelle date de révélation
 */
public record SoumissionEvaluation(Evaluation nouvelle, Optional<Evaluation> autreRevelee) {

    public SoumissionEvaluation {
        Objects.requireNonNull(nouvelle, "nouvelle");
        Objects.requireNonNull(autreRevelee, "autreRevelee");
    }
}

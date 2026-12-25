package com.kartier.domain.model.sequestre;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.SituationLitigieuse;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Ce qu'une partie lit du séquestre de sa demande (#5) : le séquestre, ce que ses litiges imposent aux fonds (#9), et
 * la date de libération automatique prévue si rien ne change d'ici là.
 *
 * @param liberationAutomatiqueLe {@code null} si aucune libération automatique n'est prévue
 *                                ({@link Sequestre#liberationAutomatiqueLe})
 */
public record EtatSequestre(Sequestre sequestre, EtatFondsLitige etatLitige, LocalDateTime liberationAutomatiqueLe) {

    public EtatSequestre {
        Objects.requireNonNull(sequestre, "sequestre");
        Objects.requireNonNull(etatLitige, "etatLitige");
    }

    public static EtatSequestre de(Sequestre sequestre, Demande demande, SituationLitigieuse situation) {
        return new EtatSequestre(sequestre, situation.etat(),
            sequestre.liberationAutomatiqueLe(demande, situation).orElse(null));
    }
}

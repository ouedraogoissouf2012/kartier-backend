package com.kartier.application.port.out;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Lecture des litiges (#9). */
public interface LoadLitigePort {

    Optional<Litige> findById(UUID id);

    /**
     * Tous les litiges de la demande, retirés compris, le plus récent d'abord. Au plus un n'est pas retiré (garanti
     * par la base) : c'est la source de {@link com.kartier.domain.model.litige.SituationLitigieuse} pour l'escrow (#5).
     */
    List<Litige> findByDemandeId(UUID demandeId);

    /** Les litiges à l'un de ces statuts, le plus ancien ouvert d'abord (file d'examen des administrateurs). */
    List<Litige> findByStatutIn(Set<StatutLitige> statuts);
}

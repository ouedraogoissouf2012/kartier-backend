package com.kartier.application.port.out;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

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

    /**
     * Une page des litiges à l'un de ces statuts, le plus ancien ouvert d'abord (date d'ouverture, puis identifiant
     * croissant), après le curseur de la pagination (file d'examen des administrateurs, #32, ADR 0013).
     */
    Tranche<Litige> findByStatutIn(Set<StatutLitige> statuts, Pagination pagination);
}

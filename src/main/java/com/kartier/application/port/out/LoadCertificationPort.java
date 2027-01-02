package com.kartier.application.port.out;

import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lecture des dossiers de badge (#38). Un prestataire qui n'a jamais demandé le badge n'a pas de dossier enregistré. */
public interface LoadCertificationPort {

    Optional<Certification> findByPrestataireId(UUID prestataireId);

    /**
     * Une page des dossiers enregistrés avec ce statut, la demande la plus ancienne d'abord (date de demande, puis
     * identifiant du prestataire croissant), après le curseur de la pagination (file d'examen, #32, ADR 0013).
     */
    Tranche<Certification> findByStatut(StatutCertification statut, Pagination pagination);

    /** L'historique complet d'un dossier, de l'action la plus ancienne à la plus récente ; vide s'il n'y en a pas. */
    List<EvenementCertification> findHistorique(UUID prestataireId);
}

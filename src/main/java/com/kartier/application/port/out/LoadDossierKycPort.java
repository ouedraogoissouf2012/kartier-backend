package com.kartier.application.port.out;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Optional;
import java.util.UUID;

/** Lecture des dossiers KYC (#8). Un prestataire qui n'a rien soumis n'a pas de dossier enregistré. */
public interface LoadDossierKycPort {

    Optional<DossierKyc> findByPrestataireId(UUID prestataireId);

    /**
     * Une page des dossiers enregistrés avec ce statut, le plus ancien soumis d'abord (date de soumission, puis
     * identifiant du prestataire croissant), après le curseur de la pagination (file d'examen, #32, ADR 0013).
     */
    Tranche<DossierKyc> findByStatut(StatutKyc statut, Pagination pagination);
}

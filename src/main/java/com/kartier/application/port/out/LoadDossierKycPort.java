package com.kartier.application.port.out;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lecture des dossiers KYC (#8). Un prestataire qui n'a rien soumis n'a pas de dossier enregistré. */
public interface LoadDossierKycPort {

    Optional<DossierKyc> findByPrestataireId(UUID prestataireId);

    /** Dossiers enregistrés avec ce statut, le plus ancien soumis d'abord (file d'examen). */
    List<DossierKyc> findByStatut(StatutKyc statut);
}

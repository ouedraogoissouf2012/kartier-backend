package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.model.kyc.DossierKyc;

/**
 * Écriture des dossiers KYC (#8), dans la transaction du use case. La base, et non une lecture antérieure, a le
 * dernier mot : une transition n'est enregistrée que si le dossier n'a pas changé depuis sa lecture.
 */
public interface SaveDossierKycPort {

    /**
     * Enregistre la transition {@code avant → apres} d'un même dossier, à condition que la base soit encore dans
     * l'état {@code avant} : aucun dossier pour une première soumission ({@code avant} NOT_SUBMITTED), sinon même
     * statut et même clé de document. La clé change à chaque soumission : un aller-retour
     * PENDING → REJECTED → PENDING est donc détecté.
     *
     * @return le dossier enregistré
     * @throws ConflitKycException si une autre requête a modifié le dossier entre-temps
     */
    DossierKyc enregistrer(DossierKyc avant, DossierKyc apres);
}

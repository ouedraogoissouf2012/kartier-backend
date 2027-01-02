package com.kartier.application.port.in;

import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;

import java.util.UUID;

/**
 * Un administrateur prend un dossier de badge en revue, attribue le badge ou refuse la demande (#38) ; un refus
 * exige un motif. Le prestataire est notifié de la décision.
 */
public interface DeciderCertificationUseCase {

    /**
     * {@code adminId} est l'utilisateur authentifié (jeton) ; {@code prestataireId} vient du chemin ; {@code cible}
     * vaut EN_REVUE, CERTIFIEE ou REFUSEE ; {@code motif} n'accompagne qu'un refus.
     */
    record Command(UUID adminId, UUID prestataireId, StatutCertification cible, String motif) {}

    Certification execute(Command command);
}

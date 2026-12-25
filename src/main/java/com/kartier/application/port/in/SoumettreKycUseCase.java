package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DossierKyc;

import java.util.UUID;

/**
 * Un prestataire soumet sa pièce d'identité pour vérification manuelle (#8). Possible s'il n'en a jamais soumis ou
 * si la précédente a été refusée ; elle remplace alors la précédente, dont le fichier est effacé.
 */
public interface SoumettreKycUseCase {

    /**
     * {@code prestataireId} est l'utilisateur authentifié (jeton). {@code contenu} est l'octet près du fichier reçu :
     * ni son nom ni le type qu'il annonce ne sont transmis, le format est déterminé par les octets.
     */
    record Command(UUID prestataireId, byte[] contenu) {}

    DossierKyc execute(Command command);
}

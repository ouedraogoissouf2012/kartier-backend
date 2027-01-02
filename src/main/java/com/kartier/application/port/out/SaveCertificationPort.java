package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.certification.Certification;

/**
 * Écriture des dossiers de badge (#38), dans la transaction du use case. La base, et non une lecture antérieure, a
 * le dernier mot : une transition n'est enregistrée que si le dossier n'a pas changé depuis sa lecture.
 */
public interface SaveCertificationPort {

    /**
     * Enregistre la transition {@code avant → apres} d'un même dossier, à condition que la base soit encore dans
     * l'état {@code avant} : aucun dossier pour une première demande ({@code avant} NON_DEMANDEE), sinon même statut
     * et même date de demande. La date change à chaque nouvelle demande : un aller-retour
     * DEMANDEE → REFUSEE → DEMANDEE est donc détecté.
     *
     * <p>L'action est aussi ajoutée à l'historique du dossier ({@link Certification#evenementCourant()}), dans la
     * même transaction : un dossier enregistré sans sa ligne d'historique, ou l'inverse, est impossible.
     *
     * @return le dossier enregistré
     * @throws ConflitCertificationException si une autre requête a modifié le dossier entre-temps
     */
    Certification enregistrer(Certification avant, Certification apres);
}

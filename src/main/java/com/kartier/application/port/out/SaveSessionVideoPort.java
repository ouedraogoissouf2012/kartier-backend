package com.kartier.application.port.out;

import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;

/**
 * Écriture des sessions de consultation vidéo (#40), dans la transaction du use case. La base, et non une lecture
 * antérieure, a le dernier mot : une transition n'est enregistrée que si la session n'a pas changé depuis sa lecture.
 */
public interface SaveSessionVideoPort {

    /**
     * Enregistre une nouvelle session (sans identifiant) et la renvoie avec son identifiant.
     *
     * <p>L'unicité d'une session vivante par demande ne se décide pas ici : elle dépend de l'heure courante et
     * revient au verrou que l'appelant pose sur la demande ({@code LockDemandePort}). V30 en garde la part
     * exprimable en SQL : au plus une session EN_COURS par demande.
     *
     * @throws ConflitSessionVideoException si la demande a déjà une session EN_COURS (dernier rempart de V30)
     */
    SessionVideo ouvrir(SessionVideo session);

    /**
     * Enregistre la transition d'une session, à condition que la base la porte encore au statut {@code statutAvant} :
     * deux « rejoindre » simultanés, ou un « raccrocher » concurrent d'un « décliner », n'en retiennent qu'un.
     *
     * @throws ConflitSessionVideoException si une autre requête a modifié la session entre-temps
     */
    SessionVideo enregistrerTransition(StatutSessionVideo statutAvant, SessionVideo apres);
}

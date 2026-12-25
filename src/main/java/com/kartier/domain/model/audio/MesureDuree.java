package com.kartier.domain.model.audio;

import java.time.Duration;

/** Mesure la durée d'un fichier d'un format donné en vérifiant sa structure. Une implémentation par format. */
interface MesureDuree {

    /**
     * @return la durée que jouera un lecteur, au plus juste sans jamais la sous-estimer ; {@link Duration#ZERO} si le
     *         fichier, bien formé, ne contient aucun échantillon
     * @throws AudioIllisible si la structure n'est pas celle du format, ou utilise une variante refusée
     */
    Duration mesurer(byte[] fichier);
}

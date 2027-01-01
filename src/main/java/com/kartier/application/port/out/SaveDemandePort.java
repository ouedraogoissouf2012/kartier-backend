package com.kartier.application.port.out;

import com.kartier.domain.model.Demande;

public interface SaveDemandePort {

    /**
     * Enregistre la demande et la rend avec son identifiant. Les noms des participants ne sont pas enregistrés (ils
     * appartiennent aux comptes) : la demande rendue porte ceux de la demande reçue, que l'appelant a déjà lus ; aucun
     * compte n'est relu (#31).
     */
    Demande save(Demande demande);
}

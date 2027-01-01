package com.kartier.application.port.out;

import com.kartier.domain.model.EtatCompte;

import java.util.Optional;
import java.util.UUID;

/**
 * Lecture de l'état d'un compte à chaque requête authentifiée (#29) : une seule ligne par sa clé primaire, sans le reste du
 * compte (ni mot de passe, ni données de profil).
 */
public interface LireEtatComptePort {

    /** L'état du compte ; vide si aucun compte ne porte cet identifiant. */
    Optional<EtatCompte> etatDe(UUID utilisateurId);
}

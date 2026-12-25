package com.kartier.domain.model.matching;

import com.kartier.domain.model.trustscore.TrustScore;

import java.util.Objects;

/**
 * Ce que l'on sait d'un service candidat au moment d'une recherche (#13), et dont son score de matching est tiré.
 *
 * @param distanceKm      distance entre le point de recherche et le quartier du prestataire, en km (finie, positive)
 * @param rayon           rayon de la recherche
 * @param trustScore      Trust Score du prestataire (#6), calculé ou non
 * @param demandesEnCours demandes du prestataire au statut EN_COURS, tous clients confondus
 * @param collaborations  collaborations réussies entre le client qui cherche et ce prestataire : demandes TERMINEE
 *                        entre eux que ce client n'a pas notées sous {@link #NOTE_SATISFAISANTE_MIN}
 */
public record CriteresMatching(double distanceKm, RayonRecherche rayon, TrustScore trustScore, long demandesEnCours,
                               long collaborations) {

    /**
     * Note minimale pour qu'une collaboration notée compte comme réussie : 3 sur 5, le milieu de l'échelle. Une note de
     * 1 ou 2 est une mauvaise expérience, qui ne doit pas faire remonter le prestataire ; une demande terminée non
     * notée compte (aucun mécontentement exprimé).
     */
    public static final int NOTE_SATISFAISANTE_MIN = 3;

    public CriteresMatching {
        if (!(Double.isFinite(distanceKm) && distanceKm >= 0)) {
            throw new IllegalArgumentException("Distance invalide : " + distanceKm);
        }
        Objects.requireNonNull(rayon, "rayon");
        Objects.requireNonNull(trustScore, "trustScore");
        if (demandesEnCours < 0 || collaborations < 0) {
            throw new IllegalArgumentException("Compteur négatif : " + demandesEnCours + " demande(s) en cours, "
                + collaborations + " collaboration(s)");
        }
    }
}

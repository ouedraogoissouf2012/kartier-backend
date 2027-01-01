package com.kartier.application.port.in;

import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.RayonRechercheInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.matching.ClassementMatching;
import com.kartier.domain.model.matching.ServiceClasse;

import java.util.List;
import java.util.UUID;

/**
 * Recherche classée par score de matching (#13) : les services disponibles autour d'un point, chacun noté au moment de
 * la recherche (distance, Trust Score, disponibilité, historique avec le client), du plus pertinent au moins pertinent
 * ({@link ClassementMatching}).
 */
public interface ComputeMatchingScoreUseCase {

    /**
     * @param clientId  l'utilisateur qui cherche : l'historique est le sien
     * @param latitude  point de recherche
     * @param longitude point de recherche
     * @param rayonKm   rayon, dans ]0, 50] km (#33)
     * @param categorie {@code null} : toutes catégories
     */
    record Query(UUID clientId, double latitude, double longitude, double rayonKm, CategorieService categorie) {}

    /**
     * @return au plus {@value ClassementMatching#RESULTATS_MAX} services, les mieux notés d'abord
     * @throws CoordonneesInvalidesException   si le point n'existe pas (latitude ou longitude hors bornes, non finie)
     * @throws RayonRechercheInvalideException si le rayon est nul, négatif, au-delà de 50 km ou non fini
     */
    List<ServiceClasse> execute(Query query);
}

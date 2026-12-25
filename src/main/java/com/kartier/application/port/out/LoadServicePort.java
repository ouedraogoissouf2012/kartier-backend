package com.kartier.application.port.out;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.vo.GeoLocation;

import java.util.List;

/** Candidats d'une recherche de services (#13), lus en une seule requête. */
public interface LoadServicePort {

    /**
     * Services disponibles des prestataires actifs dont le quartier est dans le rayon (bord compris), de la catégorie
     * demandée ({@code null} : toutes), du plus proche au plus éloigné et, à distance égale, par identifiant ; au plus
     * {@code limite}. Chaque service porte sa distance au point de recherche ({@code distanceKm}), son prestataire et
     * l'état de vérification de son compte.
     */
    List<ServiceOffert> findCandidats(GeoLocation position, RayonRecherche rayon, CategorieService categorie, int limite);
}

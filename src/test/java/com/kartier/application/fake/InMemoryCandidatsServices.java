package com.kartier.application.fake;

import com.kartier.application.port.out.LoadServicePort;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.vo.GeoLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * {@link LoadServicePort} en mémoire (substitut LSP de {@code ServicePersistenceAdapter}). Chaque service porte déjà sa
 * distance au point des recherches du test ({@code distanceKm}) : la géométrie est vérifiée sur PostgreSQL réel
 * ({@code ServicePersistenceAdapterIT}). Comme la requête réelle : seuls les services disponibles, dans le rayon (bord
 * compris) et de la catégorie demandée (toutes si {@code null}), du plus proche au plus éloigné, à distance égale par
 * identifiant, au plus {@code limite}.
 */
public class InMemoryCandidatsServices implements LoadServicePort {

    /** Appel reçu par {@link #findCandidats}. */
    public record Recherche(GeoLocation position, RayonRecherche rayon, CategorieService categorie, int limite) {}

    private final List<ServiceOffert> services = new ArrayList<>();
    private final List<Recherche> recherches = new ArrayList<>();

    public void existe(ServiceOffert service) {
        Objects.requireNonNull(service.getDistanceKm(), "distance du service au point de recherche");
        services.add(service);
    }

    @Override
    public List<ServiceOffert> findCandidats(GeoLocation position, RayonRecherche rayon, CategorieService categorie, int limite) {
        recherches.add(new Recherche(position, rayon, categorie, limite));
        return services.stream()
            .filter(ServiceOffert::isDisponible)
            .filter(s -> s.getDistanceKm() <= rayon.km())
            .filter(s -> categorie == null || categorie == s.getCategorie())
            .sorted(Comparator.comparingDouble(ServiceOffert::getDistanceKm).thenComparing(s -> s.getId().toString()))
            .limit(limite)
            .toList();
    }

    /** Appels reçus, dans l'ordre. */
    public List<Recherche> recherches() {
        return List.copyOf(recherches);
    }
}

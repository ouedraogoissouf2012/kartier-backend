package com.kartier.application.fake;

import com.kartier.application.port.out.LoadTensionQuartierPort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.User;
import com.kartier.domain.model.surge.TensionQuartier;
import com.kartier.domain.vo.GeoLocation;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Offre et demande des quartiers calculées en mémoire (substitut LSP de {@code TensionQuartierPersistenceAdapter}), avec
 * les définitions du contrat de {@link LoadTensionQuartierPort}, que sa requête SQL applique et que
 * {@code TensionQuartierPersistenceAdapterIT} vérifie sur PostgreSQL :
 * <ul>
 *   <li>demande comptée : OUVERTE, créée dans [début, fin], coordonnées renseignées, rattachée au quartier ;</li>
 *   <li>rattachement : parmi les quartiers dont la zone (centre, rayon, bord inclus) contient la demande, celui dont
 *       le centre est le plus proche ; à égalité, le plus petit identifiant dans l'ordre de PostgreSQL (celui du texte
 *       de l'UUID, pas {@link UUID#compareTo}, qui compare des entiers signés) ;</li>
 *   <li>prestataire compté : rôle PRESTATAIRE, compte actif, quartier déclaré, au moins un service disponible.</li>
 * </ul>
 * Chaque appel est enregistré, pour vérifier la fenêtre demandée par le service.
 */
public class InMemoryTensionQuartier implements LoadTensionQuartierPort {

    /** Un appel reçu : quartier et bornes de la fenêtre. */
    public record Appel(UUID quartierId, LocalDateTime debut, LocalDateTime fin) {
    }

    private record Zone(UUID id, String nom, String ville, GeoLocation centre, double rayonKm) {
    }

    private record Prestataire(User compte, List<Boolean> servicesDisponibles) {
    }

    private final Map<UUID, Zone> quartiers = new LinkedHashMap<>();
    private final List<Demande> demandes = new ArrayList<>();
    private final List<Prestataire> prestataires = new ArrayList<>();
    private final List<Appel> appels = new ArrayList<>();

    @Override
    public Optional<TensionQuartier> loadPour(UUID quartierId, LocalDateTime debut, LocalDateTime fin) {
        appels.add(new Appel(quartierId, debut, fin));
        Zone quartier = quartiers.get(quartierId);
        if (quartier == null) {
            return Optional.empty();
        }
        long demandesOuvertes = demandes.stream()
            .filter(d -> d.getStatut() == StatutDemande.OUVERTE)
            .filter(d -> !d.getCreatedAt().isBefore(debut) && !d.getCreatedAt().isAfter(fin))
            .filter(d -> d.getLatitude() != null && d.getLongitude() != null)
            .filter(d -> rattachement(new GeoLocation(d.getLatitude(), d.getLongitude())).filter(quartier::equals).isPresent())
            .count();
        long prestatairesDisponibles = prestataires.stream()
            .filter(p -> p.compte().isPrestataire() && p.compte().isActif())
            .filter(p -> quartierId.equals(p.compte().getQuartierId()))
            .filter(p -> p.servicesDisponibles().contains(Boolean.TRUE))
            .count();
        return Optional.of(new TensionQuartier(quartier.id(), quartier.nom(), quartier.ville(), demandesOuvertes, prestatairesDisponibles));
    }

    private Optional<Zone> rattachement(GeoLocation point) {
        return quartiers.values().stream()
            .filter(zone -> point.distanceKmTo(zone.centre()) <= zone.rayonKm())
            .min(Comparator.<Zone>comparingDouble(zone -> point.distanceKmTo(zone.centre()))
                .thenComparing(zone -> zone.id().toString()));
    }

    public void quartier(UUID id, String nom, String ville, double latitude, double longitude, double rayonKm) {
        quartiers.put(id, new Zone(id, nom, ville, new GeoLocation(latitude, longitude), rayonKm));
    }

    public void demande(Demande demande) {
        demandes.add(demande);
    }

    /** Un compte et la disponibilité de chacun de ses services (aucun service si rien n'est donné). */
    public void prestataire(User compte, Boolean... servicesDisponibles) {
        prestataires.add(new Prestataire(compte, List.of(servicesDisponibles)));
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}

package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadActiviteQuartiersPort;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.QuartierCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.infrastructure.persistence.repository.HeatmapJpaRepository;
import com.kartier.infrastructure.persistence.repository.HeatmapJpaRepository.LigneActivite;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Activité des quartiers (heatmap, #15) : une requête d'agrégation ({@link HeatmapJpaRepository#releverEntre}), sans
 * charger aucune entité ; ses lignes sont regroupées par quartier, les demandes hors carte à part.
 */
@Component
@RequiredArgsConstructor
public class ActiviteQuartiersPersistenceAdapter implements LoadActiviteQuartiersPort {

    private final HeatmapJpaRepository heatmapJpaRepository;

    @Override
    public ActiviteQuartiers loadEntre(LocalDateTime debut, LocalDateTime fin) {
        Map<UUID, Quartier> quartiers = new LinkedHashMap<>();
        long sansCoordonnees = 0;
        long horsZone = 0;
        for (LigneActivite ligne : heatmapJpaRepository.releverEntre(debut, fin)) {
            if (ligne.getQuartierId() == null) {
                if (Boolean.TRUE.equals(ligne.getLocalisee())) {
                    horsZone = Math.addExact(horsZone, ligne.getDemandes());
                } else {
                    sansCoordonnees = Math.addExact(sansCoordonnees, ligne.getDemandes());
                }
                continue;
            }
            Quartier quartier = quartiers.computeIfAbsent(ligne.getQuartierId(), id -> new Quartier(carte(ligne), notes(ligne)));
            if (ligne.getCategorie() != null) {
                quartier.demandes().merge(CategorieService.valueOf(ligne.getCategorie()), ligne.getDemandes(), Math::addExact);
            }
        }
        List<ActiviteQuartier> activites = quartiers.values().stream()
            .map(quartier -> new ActiviteQuartier(quartier.carte(), quartier.demandes(), quartier.notes()))
            .toList();
        return new ActiviteQuartiers(activites, new DemandesHorsCarte(sansCoordonnees, horsZone));
    }

    private static QuartierCarte carte(LigneActivite ligne) {
        return new QuartierCarte(ligne.getQuartierId(), ligne.getNom(), ligne.getVille(),
            new GeoLocation(ligne.getLatitude(), ligne.getLongitude()), ligne.getRayonKm());
    }

    private static RepartitionNotes notes(LigneActivite ligne) {
        return new RepartitionNotes(compte(ligne.getNote1()), compte(ligne.getNote2()), compte(ligne.getNote3()),
            compte(ligne.getNote4()), compte(ligne.getNote5()));
    }

    private static long compte(Long valeur) {
        return valeur == null ? 0 : valeur;
    }

    /** Quartier en cours de regroupement : sa carte, ses notes (identiques sur chaque ligne) et ses demandes. */
    private record Quartier(QuartierCarte carte, RepartitionNotes notes, Map<CategorieService, Long> demandes) {
        Quartier(QuartierCarte carte, RepartitionNotes notes) {
            this(carte, notes, new EnumMap<>(CategorieService.class));
        }
    }
}

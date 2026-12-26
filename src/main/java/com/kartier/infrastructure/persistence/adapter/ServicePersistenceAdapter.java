package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadServicePort;
import com.kartier.application.port.out.SaveServicePort;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.domain.vo.Tarif;
import com.kartier.infrastructure.persistence.entity.ServiceOffertEntity;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ServicePersistenceAdapter implements LoadServicePort, SaveServicePort {

    private static final Logger LOG = LoggerFactory.getLogger(ServicePersistenceAdapter.class);

    private final ServiceOffertJpaRepository repository;

    /**
     * Une ligne de plus que la limite est lue : si elle existe, le rayon contient plus de candidats que la recherche
     * n'en note, et c'est journalisé (les plus éloignés ne sont pas classés, voir {@code ComputeMatchingScoreService}).
     */
    @Override
    public List<ServiceOffert> findCandidats(GeoLocation position, RayonRecherche rayon, CategorieService categorie, int limite) {
        String cat = categorie != null ? categorie.name() : null;
        List<Object[]> lignes = repository.findCandidatsRaw(position.latitude(), position.longitude(), rayon.km(), cat,
            Math.addExact(limite, 1));
        if (lignes.size() > limite) {
            LOG.warn("Recherche : plus de {} candidats dans un rayon de {} km (catégorie {}) ; seuls les {} plus proches sont classés",
                limite, rayon.km(), cat != null ? cat : "toutes", limite);
            lignes = lignes.subList(0, limite);
        }
        return lignes.stream().map(ServicePersistenceAdapter::candidat).toList();
    }

    @Override
    public ServiceOffert save(ServiceOffert service) {
        ServiceOffertEntity entity = ServiceOffertEntity.builder()
            .prestataireId(service.getPrestataireId())
            .categorie(service.getCategorie())
            .titre(service.getTitre())
            .description(service.getDescription())
            .tarif(service.getTarif())
            .disponible(service.isDisponible())
            .build();

        ServiceOffertEntity saved = repository.save(entity);

        return ServiceOffert.builder()
            .id(saved.getId())
            .prestataireId(saved.getPrestataireId())
            .categorie(saved.getCategorie())
            .titre(saved.getTitre())
            .description(saved.getDescription())
            .tarif(saved.getTarif())
            .disponible(saved.isDisponible())
            .createdAt(saved.getCreatedAt())
            .build();
    }

    /**
     * Une ligne de {@code findCandidatsRaw}, colonne par colonne. Les types sont ceux du pilote PostgreSQL ; une date
     * arrive en {@link Timestamp} (sa forme texte, « 2026-12-25 06:20:58.1 », n'est pas lisible par
     * {@link LocalDateTime#parse} : c'est ce qui faisait échouer toute recherche non vide avant #13).
     */
    private static ServiceOffert candidat(Object[] ligne) {
        return ServiceOffert.builder()
            .id(uuid(ligne[0]))
            .prestataireId(uuid(ligne[1]))
            .categorie(CategorieService.valueOf((String) ligne[2]))
            .titre((String) ligne[3])
            .description((String) ligne[4])
            .tarif(tarif(ligne[5]))
            .disponible((Boolean) ligne[6])
            .createdAt(dateHeure(ligne[7]))
            .prestataireNom((String) ligne[8])
            .prestatairePhotoUrl((String) ligne[9])
            .prestataireLatitude(nombre(ligne[10]))
            .prestataireLongitude(nombre(ligne[11]))
            .prestataireVerifie((Boolean) ligne[12])
            .distanceKm(nombre(ligne[13]))
            .build();
    }

    private static UUID uuid(Object valeur) {
        return valeur instanceof UUID id ? id : UUID.fromString(valeur.toString());
    }

    private static Double nombre(Object valeur) {
        return valeur == null ? null : ((Number) valeur).doubleValue();
    }

    /** Colonne {@code tarif} (BIGINT, V27) : francs CFA entiers, ou {@code null} (prix à discuter). */
    private static Tarif tarif(Object valeur) {
        return valeur == null ? null : new Tarif(((Number) valeur).longValue());
    }

    private static LocalDateTime dateHeure(Object valeur) {
        if (valeur == null) {
            return null;
        }
        if (valeur instanceof LocalDateTime dateHeure) {
            return dateHeure;
        }
        if (valeur instanceof Timestamp horodatage) {
            return horodatage.toLocalDateTime();
        }
        throw new IllegalStateException("Date de création d'un type inattendu : " + valeur.getClass().getName());
    }
}

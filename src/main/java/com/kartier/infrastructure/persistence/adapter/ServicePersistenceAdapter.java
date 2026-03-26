package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadServicePort;
import com.kartier.application.port.out.SaveServicePort;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.infrastructure.persistence.entity.ServiceOffertEntity;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ServicePersistenceAdapter implements LoadServicePort, SaveServicePort {

    private final ServiceOffertJpaRepository repository;

    @Override
    public List<ServiceOffert> findNearby(
        double latitude,
        double longitude,
        double rayonKm,
        CategorieService categorie
    ) {
        String cat = categorie != null ? categorie.name() : null;
        return repository.findNearbyRaw(latitude, longitude, rayonKm, cat)
            .stream()
            .map(this::mapRow)
            .toList();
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

    private ServiceOffert mapRow(Object[] row) {
        return ServiceOffert.builder()
            .id(UUID.fromString(row[0].toString()))
            .prestataireId(UUID.fromString(row[1].toString()))
            .categorie(CategorieService.valueOf(row[2].toString()))
            .titre(row[3].toString())
            .description(row[4] != null ? row[4].toString() : null)
            .tarif(row[5] != null ? new BigDecimal(row[5].toString()) : null)
            .disponible(Boolean.parseBoolean(row[6].toString()))
            .createdAt(row[7] != null ? LocalDateTime.parse(row[7].toString()) : null)
            .prestataireNom(row[8] != null ? row[8].toString() : null)
            .prestatairePhotoUrl(row[9] != null ? row[9].toString() : null)
            .prestataireLatitude(row[10] != null ? Double.parseDouble(row[10].toString()) : null)
            .prestataireLongitude(row[11] != null ? Double.parseDouble(row[11].toString()) : null)
            .prestataireVerifie(row[12] != null && Boolean.parseBoolean(row[12].toString()))
            .distanceKm(row[13] != null ? Double.parseDouble(row[13].toString()) : null)
            .build();
    }
}

package com.kartier.application.fake;

import com.kartier.application.port.out.SaveServicePort;
import com.kartier.domain.model.ServiceOffert;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Enregistrement en mémoire des services offerts ; attribue un identifiant comme l'adapter réel. */
public class InMemoryServiceStore implements SaveServicePort {

    private final List<ServiceOffert> enregistres = new ArrayList<>();

    @Override
    public ServiceOffert save(ServiceOffert service) {
        ServiceOffert persiste = ServiceOffert.builder()
            .id(UUID.randomUUID())
            .prestataireId(service.getPrestataireId())
            .categorie(service.getCategorie())
            .titre(service.getTitre())
            .description(service.getDescription())
            .tarif(service.getTarif())
            .disponible(service.isDisponible())
            .build();
        enregistres.add(persiste);
        return persiste;
    }

    public List<ServiceOffert> enregistres() {
        return List.copyOf(enregistres);
    }
}

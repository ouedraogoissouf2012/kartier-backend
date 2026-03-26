package com.kartier.application.service;

import com.kartier.application.port.in.CreateServiceUseCase;
import com.kartier.application.port.out.SaveServicePort;
import com.kartier.domain.model.ServiceOffert;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CreateServiceService implements CreateServiceUseCase {

    private final SaveServicePort saveServicePort;

    public CreateServiceService(SaveServicePort saveServicePort) {
        this.saveServicePort = saveServicePort;
    }

    @Override
    public ServiceOffert execute(Command command) {
        ServiceOffert service = ServiceOffert.builder()
            .prestataireId(command.prestataireId())
            .categorie(command.categorie())
            .titre(command.titre())
            .description(command.description())
            .tarif(command.tarif())
            .disponible(true)
            .build();

        return saveServicePort.save(service);
    }
}

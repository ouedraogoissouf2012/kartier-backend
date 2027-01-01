package com.kartier.application.service;

import com.kartier.application.port.in.CreateServiceUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveServicePort;
import com.kartier.domain.exception.AccesServiceRefuseException;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.User;
import com.kartier.domain.vo.Tarif;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publication d'un service par un prestataire. Le compte est relu en base avant toute écriture (#24) : seul un prestataire
 * actif publie, quel que soit le rôle inscrit dans son jeton. Voir l'ADR 0007. Le tarif saisi devient ensuite un
 * {@link Tarif} du domaine (#33, ADR 0014) : contrôles dans l'ordre accès, saisie.
 */
@Service
@Transactional
public class CreateServiceService implements CreateServiceUseCase {

    private final LoadUserPort loadUserPort;
    private final SaveServicePort saveServicePort;

    public CreateServiceService(LoadUserPort loadUserPort, SaveServicePort saveServicePort) {
        this.loadUserPort = loadUserPort;
        this.saveServicePort = saveServicePort;
    }

    @Override
    public ServiceOffert execute(Command command) {
        User prestataire = loadUserPort.findById(command.prestataireId())
            .filter(User::isPrestataire)
            .orElseThrow(AccesServiceRefuseException::reserveAuxPrestataires);
        if (!prestataire.isActif()) {
            throw AccesServiceRefuseException.compteDesactive();
        }

        ServiceOffert service = ServiceOffert.builder()
            .prestataireId(prestataire.getId())
            .categorie(command.categorie())
            .titre(command.titre())
            .description(command.description())
            .tarif(Tarif.facultatif(command.tarif()).orElse(null))
            .disponible(true)
            .build();

        return saveServicePort.save(service);
    }
}

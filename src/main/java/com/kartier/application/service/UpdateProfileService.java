package com.kartier.application.service;

import com.kartier.application.port.in.UpdateProfileUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UpdateProfileService implements UpdateProfileUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;

    public UpdateProfileService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
    }

    @Override
    public User execute(Command command) {
        User existing = loadUserPort.findById(command.userId())
            .orElseThrow(() -> new RuntimeException("Utilisateur introuvable"));

        // Le domaine ne change que les champs du profil : vérification, activation, rôle et dates sont conservés (#26).
        return updateUserPort.update(
            existing.modifierProfil(command.nom(), command.telephone(), command.photoUrl(), command.quartierId()));
    }
}

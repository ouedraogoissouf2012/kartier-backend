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

        User updated = User.builder()
            .id(existing.getId())
            .nom(command.nom() != null ? command.nom() : existing.getNom())
            .email(existing.getEmail())
            .telephone(command.telephone() != null ? command.telephone() : existing.getTelephone())
            .password(existing.getPassword())
            .role(existing.getRole())
            .photoUrl(command.photoUrl() != null ? command.photoUrl() : existing.getPhotoUrl())
            .quartierId(command.quartierId() != null ? command.quartierId() : existing.getQuartierId())
            .actif(existing.isActif())
            .build();

        return updateUserPort.update(updated);
    }
}

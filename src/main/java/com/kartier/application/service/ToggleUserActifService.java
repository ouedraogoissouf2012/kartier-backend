package com.kartier.application.service;

import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional
public class ToggleUserActifService implements ToggleUserActifUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;

    public ToggleUserActifService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
    }

    @Override
    public User execute(UUID userId) {
        User user = loadUserPort.findById(userId)
            .orElseThrow(() -> new IllegalArgumentException("Utilisateur introuvable : " + userId));

        if (user.isAdmin()) {
            throw new IllegalStateException("Impossible de modifier le statut d'un administrateur");
        }

        User toggled = User.builder()
            .id(user.getId())
            .nom(user.getNom())
            .email(user.getEmail())
            .telephone(user.getTelephone())
            .password(user.getPassword())
            .role(user.getRole())
            .photoUrl(user.getPhotoUrl())
            .quartierId(user.getQuartierId())
            .actif(!user.isActif())
            .createdAt(user.getCreatedAt())
            .build();

        return updateUserPort.update(toggled);
    }
}

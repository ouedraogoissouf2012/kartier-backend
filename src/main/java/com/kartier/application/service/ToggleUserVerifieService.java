package com.kartier.application.service;

import com.kartier.application.port.in.ToggleUserVerifieUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional
public class ToggleUserVerifieService implements ToggleUserVerifieUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;

    public ToggleUserVerifieService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
    }

    @Override
    public User execute(UUID userId) {
        User user = loadUserPort.findById(userId)
            .orElseThrow(() -> new IllegalArgumentException("Utilisateur introuvable : " + userId));

        // toBuilder() recopie tous les champs : seul « vérifié » change (cf. #26 pour les autres services).
        return updateUserPort.update(user.toBuilder().verifie(!user.isVerifie()).build());
    }
}

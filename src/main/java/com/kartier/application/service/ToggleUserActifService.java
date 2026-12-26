package com.kartier.application.service;

import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.exception.AccesUtilisateurRefuseException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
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
        User user = loadUserPort.findById(userId).orElseThrow(UtilisateurIntrouvableException::new);

        if (user.isAdmin()) {
            throw AccesUtilisateurRefuseException.administrateurNonModifiable();
        }

        // Seule l'activation change : vérification, identité et dates sont conservées (#26).
        return updateUserPort.update(user.basculerActivation());
    }
}

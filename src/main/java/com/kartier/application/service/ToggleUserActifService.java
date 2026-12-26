package com.kartier.application.service;

import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.out.FermerSessionsTempsReelPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.exception.AccesUtilisateurRefuseException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Désactive ou réactive un compte (administration). Chaque bascule change la version des jetons : les jetons émis avant
 * sont refusés dès la requête suivante (#29), et les sessions temps réel ouvertes avec eux sont fermées après validation.
 */
@Service
@Transactional
public class ToggleUserActifService implements ToggleUserActifUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;
    private final FermerSessionsTempsReelPort fermerSessions;

    public ToggleUserActifService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort,
                                  FermerSessionsTempsReelPort fermerSessions) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
        this.fermerSessions = fermerSessions;
    }

    @Override
    public User execute(UUID userId) {
        User user = loadUserPort.findById(userId).orElseThrow(UtilisateurIntrouvableException::new);

        if (user.isAdmin()) {
            throw AccesUtilisateurRefuseException.administrateurNonModifiable();
        }

        // Seules l'activation et la version des jetons changent : vérification, identité et dates sont conservées (#26).
        User modifie = updateUserPort.update(user.basculerActivation());
        fermerSessions.fermerSessions(modifie.getId(), modifie.etatCompte().refusDesJetonsAnterieurs());
        return modifie;
    }
}

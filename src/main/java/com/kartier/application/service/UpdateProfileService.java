package com.kartier.application.service;

import com.kartier.application.port.in.UpdateProfileUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.application.port.out.VerifierQuartierPort;
import com.kartier.domain.exception.QuartierInconnuException;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UpdateProfileService implements UpdateProfileUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;
    private final VerifierQuartierPort verifierQuartierPort;

    public UpdateProfileService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort,
                                VerifierQuartierPort verifierQuartierPort) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
        this.verifierQuartierPort = verifierQuartierPort;
    }

    @Override
    public User execute(Command command) {
        User existing = loadUserPort.findById(command.userId()).orElseThrow(UtilisateurIntrouvableException::new);
        // Quartier inconnu : saisie invalide (400), au lieu de la violation de clé étrangère à l'écriture (500 avant #28).
        if (command.quartierId() != null && !verifierQuartierPort.existe(command.quartierId())) {
            throw new QuartierInconnuException();
        }

        // Le domaine ne change que les champs du profil : vérification, activation, rôle et dates sont conservés (#26).
        return updateUserPort.update(
            existing.modifierProfil(command.nom(), command.telephone(), command.photoUrl(), command.quartierId()));
    }
}

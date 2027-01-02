package com.kartier.application.service;

import com.kartier.application.port.in.AmorcerAdministrateurUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.PolitiqueMotDePasse;
import com.kartier.domain.model.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional
public class AmorcerAdministrateurService implements AmorcerAdministrateurUseCase {

    /**
     * Depuis #35, l'amorçage et l'inscription publique partagent {@link PolitiqueMotDePasse} : ce compte ouvre
     * toute l'administration, il ne peut pas être moins bien protégé qu'un compte client. La politique ajoute
     * ici la borne haute de 72 octets qui manquait, sans quoi BCrypt aurait tronqué un mot de passe plus long.
     */
    static final int LONGUEUR_MINIMALE = PolitiqueMotDePasse.LONGUEUR_MINIMALE;

    private final LoadUserPort loadUserPort;
    private final SaveUserPort saveUserPort;
    private final UpdateUserPort updateUserPort;
    private final PasswordEncoder passwordEncoder;

    public AmorcerAdministrateurService(LoadUserPort loadUserPort,
                                        SaveUserPort saveUserPort,
                                        UpdateUserPort updateUserPort,
                                        PasswordEncoder passwordEncoder) {
        this.loadUserPort = loadUserPort;
        this.saveUserPort = saveUserPort;
        this.updateUserPort = updateUserPort;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Resultat execute(Command command) {
        if (command.email() == null || command.email().isBlank()) {
            throw new IllegalArgumentException("L'email de l'administrateur est obligatoire");
        }
        try {
            PolitiqueMotDePasse.exiger(command.motDePasse());
        } catch (IllegalArgumentException nonConforme) {
            throw new IllegalArgumentException(
                "Le mot de passe de l'administrateur est refusé : " + nonConforme.getMessage(), nonConforme);
        }

        Optional<User> existant = loadUserPort.findByEmail(command.email());
        if (existant.isEmpty()) {
            saveUserPort.save(User.nouvelAdministrateur(command.email(), passwordEncoder.encode(command.motDePasse())));
            return Resultat.CREE;
        }

        User compte = existant.get();
        if (!compte.isAdmin()) {
            throw new IllegalStateException(
                "Le compte " + command.email() + " existe et n'est pas administrateur : il n'est pas promu");
        }
        if (compte.isActif()) {
            return Resultat.DEJA_ACTIF;
        }
        // Un administrateur ne peut être désactivé que par V12 (ToggleUserActif refuse les admins) : c'est un verrouillage.
        updateUserPort.update(compte.reactiver(passwordEncoder.encode(command.motDePasse())));
        return Resultat.REACTIVE;
    }
}

package com.kartier.application.service;

import com.kartier.application.port.in.AmorcerAdministrateurUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional
public class AmorcerAdministrateurService implements AmorcerAdministrateurUseCase {

    /** Plus exigeant que l'inscription publique : ce compte ouvre toute l'administration. */
    static final int LONGUEUR_MINIMALE = 12;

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
        if (command.motDePasse() == null || command.motDePasse().length() < LONGUEUR_MINIMALE) {
            throw new IllegalArgumentException(
                "Le mot de passe de l'administrateur doit contenir au moins " + LONGUEUR_MINIMALE + " caractères");
        }

        Optional<User> existant = loadUserPort.findByEmail(command.email());
        if (existant.isEmpty()) {
            saveUserPort.save(User.builder()
                .nom("Administrateur")
                .email(command.email())
                .password(passwordEncoder.encode(command.motDePasse()))
                .role(UserRole.ADMIN)
                .actif(true)
                .build());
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
        updateUserPort.update(compte.toBuilder()
            .password(passwordEncoder.encode(command.motDePasse()))
            .actif(true)
            .build());
        return Resultat.REACTIVE;
    }
}

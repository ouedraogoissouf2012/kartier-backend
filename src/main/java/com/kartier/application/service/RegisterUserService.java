package com.kartier.application.service;

import com.kartier.application.port.in.RegisterUserUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.domain.exception.RoleInscriptionInterditException;
import com.kartier.domain.exception.UserAlreadyExistsException;
import com.kartier.domain.model.PolitiqueMotDePasse;
import com.kartier.domain.model.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RegisterUserService implements RegisterUserUseCase {

    private final LoadUserPort loadUserPort;
    private final SaveUserPort saveUserPort;
    private final GenerateTokenPort generateTokenPort;
    private final PasswordEncoder passwordEncoder;

    public RegisterUserService(
        LoadUserPort loadUserPort,
        SaveUserPort saveUserPort,
        GenerateTokenPort generateTokenPort,
        PasswordEncoder passwordEncoder
    ) {
        this.loadUserPort = loadUserPort;
        this.saveUserPort = saveUserPort;
        this.generateTokenPort = generateTokenPort;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Result execute(Command command) {
        // Contrôlé ici et pas seulement dans l'API : tout appelant (web, mobile, USSD…) passe par ce use case (#20).
        if (command.role() == null || !command.role().estOuvertALInscription()) {
            throw new RoleInscriptionInterditException(command.role());
        }
        // Même raison pour le mot de passe (#35) : la validation du DTO donne un 400 lisible, celle-ci garantit
        // l'invariant quel que soit le point d'entrée, et ferme la borne des 72 octets que BCrypt tronquerait.
        PolitiqueMotDePasse.exiger(command.password());
        if (loadUserPort.existsByEmail(command.email())) {
            throw new UserAlreadyExistsException(command.email());
        }

        User saved = saveUserPort.save(User.inscrire(
            command.nom(), command.email(), command.telephone(), passwordEncoder.encode(command.password()), command.role()));
        String token = generateTokenPort.generateToken(saved);

        return new Result(
            token,
            saved.getId().toString(),
            saved.getNom(),
            saved.getEmail(),
            saved.getRole()
        );
    }
}

package com.kartier.application.service;

import com.kartier.application.port.in.LoginUserUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.model.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LoginUserService implements LoginUserUseCase {

    private final LoadUserPort loadUserPort;
    private final GenerateTokenPort generateTokenPort;
    private final PasswordEncoder passwordEncoder;

    public LoginUserService(
        LoadUserPort loadUserPort,
        GenerateTokenPort generateTokenPort,
        PasswordEncoder passwordEncoder
    ) {
        this.loadUserPort = loadUserPort;
        this.generateTokenPort = generateTokenPort;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Result execute(Command command) {
        User user = loadUserPort.findByEmail(command.email())
            .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(command.password(), user.getPassword())) {
            throw new InvalidCredentialsException();
        }

        // Refus explicite (#29), seulement après le mot de passe : qui ne le connaît pas n'apprend rien de l'état du compte.
        if (!user.isActif()) {
            throw new CompteDesactiveException();
        }

        // Le jeton porte la version des jetons du compte : une (dés)activation ultérieure le révoque (#29).
        String token = generateTokenPort.generateToken(user);

        return new Result(
            token,
            user.getId().toString(),
            user.getNom(),
            user.getEmail(),
            user.getRole()
        );
    }
}

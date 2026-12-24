package com.kartier.web.controller;

import com.kartier.application.port.in.LoginUserUseCase;
import com.kartier.application.port.in.RegisterUserUseCase;
import com.kartier.web.dto.request.LoginRequest;
import com.kartier.web.dto.request.RegisterRequest;
import com.kartier.web.dto.response.AuthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentification", description = "Inscription et connexion")
public class AuthController {

    private final RegisterUserUseCase registerUserUseCase;
    private final LoginUserUseCase loginUserUseCase;

    @PostMapping("/register")
    @Operation(summary = "Créer un compte")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        var result = registerUserUseCase.execute(new RegisterUserUseCase.Command(
            request.nom(),
            request.email(),
            request.telephone(),
            request.password(),
            request.role().versRole()
        ));

        return ResponseEntity.status(HttpStatus.CREATED).body(new AuthResponse(
            result.token(),
            result.userId(),
            result.nom(),
            result.email(),
            result.role()
        ));
    }

    @PostMapping("/login")
    @Operation(summary = "Se connecter")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        var result = loginUserUseCase.execute(
            new LoginUserUseCase.Command(request.email(), request.password())
        );

        return ResponseEntity.ok(new AuthResponse(
            result.token(),
            result.userId(),
            result.nom(),
            result.email(),
            result.role()
        ));
    }
}

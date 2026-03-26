package com.kartier.application.port.in;

import com.kartier.domain.model.UserRole;

public interface RegisterUserUseCase {

    record Command(
        String nom,
        String email,
        String telephone,
        String password,
        UserRole role
    ) {}

    Result execute(Command command);

    record Result(
        String token,
        String userId,
        String nom,
        String email,
        UserRole role
    ) {}
}

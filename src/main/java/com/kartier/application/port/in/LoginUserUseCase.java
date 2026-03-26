package com.kartier.application.port.in;

import com.kartier.domain.model.UserRole;

public interface LoginUserUseCase {

    record Command(String email, String password) {}

    Result execute(Command command);

    record Result(
        String token,
        String userId,
        String nom,
        String email,
        UserRole role
    ) {}
}

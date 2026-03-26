package com.kartier.application.port.in;

import com.kartier.domain.model.User;
import java.util.UUID;

public interface UpdateProfileUseCase {

    record Command(
        UUID userId,
        String nom,
        String telephone,
        String photoUrl,
        UUID quartierId
    ) {}

    User execute(Command command);
}

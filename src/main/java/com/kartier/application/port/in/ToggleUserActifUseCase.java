package com.kartier.application.port.in;

import com.kartier.domain.model.User;
import java.util.UUID;

public interface ToggleUserActifUseCase {
    User execute(UUID userId);
}

package com.kartier.application.port.in;

import com.kartier.domain.model.PrestataireProfile;
import java.util.UUID;

public interface GetPrestataireProfileUseCase {
    PrestataireProfile execute(UUID prestataireId);
}

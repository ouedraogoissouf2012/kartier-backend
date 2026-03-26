package com.kartier.web.dto.request;

import jakarta.validation.constraints.Size;
import java.util.UUID;

public record UpdateProfileRequest(
    @Size(min = 2, max = 100) String nom,
    @Size(max = 20) String telephone,
    @Size(max = 500) String photoUrl,
    UUID quartierId
) {}

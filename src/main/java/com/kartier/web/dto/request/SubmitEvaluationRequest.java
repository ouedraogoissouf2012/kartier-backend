package com.kartier.web.dto.request;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record SubmitEvaluationRequest(
    @NotNull UUID evalueId,
    UUID demandeId,
    @Min(1) @Max(5) int note,
    @Size(max = 500) String commentaire
) {}

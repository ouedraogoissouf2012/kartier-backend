package com.kartier.web.dto.request;

import com.kartier.domain.model.CategorieService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateServiceRequest(

    @NotNull(message = "La catégorie est obligatoire")
    CategorieService categorie,

    @NotBlank(message = "Le titre est obligatoire")
    @Size(min = 3, max = 150)
    String titre,

    @Size(max = 1000)
    String description,

    BigDecimal tarif
) {}

package com.kartier.web.dto.request;

import com.kartier.domain.model.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(

    @NotBlank(message = "Le nom est obligatoire")
    @Size(min = 2, max = 100)
    String nom,

    @NotBlank(message = "L'email est obligatoire")
    @Email(message = "Format d'email invalide")
    String email,

    @Size(max = 20)
    String telephone,

    @NotBlank(message = "Le mot de passe est obligatoire")
    @Size(min = 6, message = "Le mot de passe doit contenir au moins 6 caractères")
    String password,

    @NotNull(message = "Le rôle est obligatoire")
    UserRole role
) {}

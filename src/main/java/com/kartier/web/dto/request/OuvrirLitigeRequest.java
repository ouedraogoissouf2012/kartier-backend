package com.kartier.web.dto.request;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Corps de {@code POST /api/v1/disputes}. L'auteur n'y figure pas : c'est l'utilisateur du jeton. Un champ inconnu
 * (auteur, statut, décision glissés dans le corps) est ignoré. Le domaine contrôle en plus la longueur minimale de la
 * description, les caractères de contrôle et l'adéquation du motif à la partie qui l'invoque.
 */
public record OuvrirLitigeRequest(
    @NotNull(message = "La demande est obligatoire")
    UUID demandeId,

    @NotNull(message = "Le motif est obligatoire")
    MotifLitige motif,

    @NotBlank(message = "La description est obligatoire")
    @Size(max = Litige.DESCRIPTION_LONGUEUR_MAX, message = "La description ne doit pas dépasser {max} caractères")
    String description
) {}

package com.kartier.web.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * Corps de {@code POST /api/v1/tracking/{demandeId}/position} (#11) : la position actuelle du prestataire, en degrés
 * décimaux (WGS 84). Ni l'auteur, ni la demande, ni l'heure n'y figurent : l'auteur est l'utilisateur du jeton, la
 * demande vient du chemin, l'heure de l'horloge du serveur. Tout autre champ (précision, horodatage du téléphone,
 * identifiant) est ignoré et n'est jamais stocké.
 *
 * <p>Seule la présence est contrôlée ici. Les bornes ([-90, 90], [-180, 180], valeurs finies) sont vérifiées par le
 * domaine, après l'accès : un tiers reçoit 403, pas une indication sur sa saisie.
 */
public record PublierPositionRequest(
    @NotNull(message = "La latitude est obligatoire")
    Double latitude,

    @NotNull(message = "La longitude est obligatoire")
    Double longitude
) {}

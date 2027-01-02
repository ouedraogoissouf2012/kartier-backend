package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record PrestataireProfileResponse(
    UUID id,
    String nom,
    String email,
    String telephone,
    String photoUrl,
    String quartierNom,
    Double noteMoyenne,
    long nbEvaluations,
    // Badge « Artisan Certifié Kartier » (#38), attribué par l'administration après examen de la demande.
    boolean certifie,
    List<ServiceItem> services,
    List<EvaluationItem> evaluations
) {
    /** @param tarif francs CFA entiers (#33) ; {@code null} : prix à discuter */
    public record ServiceItem(
        UUID id,
        CategorieService categorie,
        String titre,
        String description,
        Long tarif,
        boolean disponible
    ) {}

    public record EvaluationItem(
        UUID id,
        String evaluateurNom,
        int note,
        String commentaire,
        LocalDateTime createdAt
    ) {}
}

package com.kartier.web.dto.response;

import com.kartier.domain.model.StatutDevis;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Un devis tel que l'API le présente (#49). {@code montantXof} est un entier de francs CFA ; {@code expireLe} est
 * l'échéance au-delà de laquelle un devis {@code PROPOSE} ne peut plus être accepté ; {@code clotureLe} est la date
 * d'acceptation, de refus ou de remplacement ({@code null} tant que le devis est en attente).
 */
public record DevisResponse(
    UUID id,
    UUID demandeId,
    UUID prestataireId,
    long montantXof,
    String description,
    StatutDevis statut,
    LocalDateTime proposeLe,
    LocalDateTime expireLe,
    LocalDateTime clotureLe
) {}

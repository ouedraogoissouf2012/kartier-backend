package com.kartier.web.dto.request;

import com.kartier.domain.model.Devis;
import com.kartier.web.validation.MontantEntier;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Corps de {@code POST /api/v1/demandes/{id}/devis}. Ni l'auteur ni la demande n'y figurent : l'auteur est
 * l'utilisateur du jeton, la demande vient du chemin. Un champ inconnu (par exemple un identifiant glissé dans le
 * corps) est ignoré.
 *
 * <p>{@code montantXof} est un {@link BigDecimal} pour <b>refuser</b> un montant décimal : avec un type entier,
 * Jackson tronquerait {@code 25000.5} en {@code 25000} sans erreur. Une valeur entière écrite avec des zéros
 * décimaux ({@code 25000.0}) est acceptée ({@link MontantEntier}). Les bornes sont celles du domaine.
 */
public record ProposerDevisRequest(
    @NotNull(message = "Le montant est obligatoire")
    @MontantEntier
    @Min(value = Devis.MONTANT_MIN_XOF, message = "Le montant doit être d'au moins {value} FCFA")
    @Max(value = Devis.MONTANT_MAX_XOF, message = "Le montant ne doit pas dépasser {value} FCFA")
    BigDecimal montantXof,

    @NotBlank(message = "La description est obligatoire")
    @Size(max = Devis.DESCRIPTION_LONGUEUR_MAX, message = "La description ne doit pas dépasser {max} caractères")
    String description
) {}

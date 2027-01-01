package com.kartier.web.dto.request;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.vo.Tarif;
import com.kartier.web.validation.MontantEntier;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Corps de {@code POST /api/v1/services}. Le prestataire est celui du jeton.
 *
 * <p>{@code tarif} (#33, ADR 0014) : francs CFA par heure, facultatif ({@code null} ou absent : prix à discuter). Comme le
 * montant d'un devis, c'est un {@link BigDecimal} pour <b>refuser</b> une valeur décimale au lieu de la tronquer ; une
 * valeur entière écrite avec des zéros décimaux ({@code 15000.0}, un {@code double} de Dart) est acceptée. Les bornes sont
 * celles du domaine ({@link Tarif}), qui reste seul juge : ces contraintes ne font que répondre 400 avant toute lecture.
 */
public record CreateServiceRequest(

    @NotNull(message = "La catégorie est obligatoire")
    CategorieService categorie,

    @NotBlank(message = "Le titre est obligatoire")
    @Size(min = 3, max = 150)
    String titre,

    @Size(max = 1000)
    String description,

    @MontantEntier(message = "Le tarif doit être un nombre entier de francs CFA, sans décimale")
    @Min(value = Tarif.MIN_XOF, message = "Le tarif doit être d'au moins {value} FCFA (sans tarif : prix à discuter)")
    @Max(value = Tarif.MAX_XOF, message = "Le tarif ne doit pas dépasser {value} FCFA")
    BigDecimal tarif
) {}

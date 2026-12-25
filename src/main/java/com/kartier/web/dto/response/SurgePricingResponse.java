package com.kartier.web.dto.response;

import com.kartier.domain.model.surge.PalierSurge;
import com.kartier.domain.model.surge.SurgePricing;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Surge pricing d'un quartier (#14). Un <b>indicateur</b> : rien n'est appliqué automatiquement à un devis ni à un
 * paiement. Les comptes, le ratio, la fenêtre et la grille sont renvoyés pour que le client puisse expliquer la
 * majoration (transparence).
 *
 * @param quartierId              le quartier demandé
 * @param quartierNom             son nom
 * @param ville                   sa ville
 * @param multiplicateur          majoration indicative, au centième : 1.00 (aucune), 1.25, 1.50 ou 2.00 ; jamais au-delà du plafond
 * @param palier                  rang du palier franchi (1 à 3), 0 si aucun
 * @param plafond                 multiplicateur maximal de la grille (2.50)
 * @param plafonne                vrai si le palier franchi dépassait le plafond (impossible avec la grille actuelle)
 * @param ratio                   demandes ouvertes / max(prestataires disponibles, 1), au centième supérieur
 * @param demandesOuvertes        demandes ouvertes rattachées au quartier, créées dans la fenêtre
 * @param prestatairesDisponibles prestataires actifs du quartier ayant au moins un service disponible
 * @param fenetreDebut            début de la fenêtre des demandes (inclus), heure locale du serveur
 * @param fenetreFin              instant du calcul, fin de la fenêtre (incluse)
 * @param paliers                 la grille : un palier s'applique quand le ratio est strictement supérieur à son seuil
 */
public record SurgePricingResponse(
    UUID quartierId,
    String quartierNom,
    String ville,
    BigDecimal multiplicateur,
    int palier,
    BigDecimal plafond,
    boolean plafonne,
    BigDecimal ratio,
    long demandesOuvertes,
    long prestatairesDisponibles,
    LocalDateTime fenetreDebut,
    LocalDateTime fenetreFin,
    List<Palier> paliers
) {

    /**
     * @param ratioSuperieurA seuil : le palier s'applique quand le ratio lui est strictement supérieur
     * @param multiplicateur  multiplicateur du palier, au centième
     */
    public record Palier(BigDecimal ratioSuperieurA, BigDecimal multiplicateur) {
        static Palier from(PalierSurge palier) {
            return new Palier(palier.ratioSuperieurA(), palier.multiplicateur());
        }
    }

    public static SurgePricingResponse from(SurgePricing surge) {
        return new SurgePricingResponse(
            surge.tension().quartierId(),
            surge.tension().nom(),
            surge.tension().ville(),
            surge.majoration().multiplicateur(),
            surge.majoration().palier(),
            surge.grille().plafond(),
            surge.majoration().plafonne(),
            surge.majoration().ratio(),
            surge.tension().demandesOuvertes(),
            surge.tension().prestatairesDisponibles(),
            surge.fenetreDebut(),
            surge.fenetreFin(),
            surge.grille().paliers().stream().map(Palier::from).toList());
    }
}

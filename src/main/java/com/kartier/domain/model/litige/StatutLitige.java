package com.kartier.domain.model.litige;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Cycle de vie d'un litige (#9) : signalement ({@link #OPEN}), médiation ({@link #MEDIATION}), arbitrage
 * ({@link #ARBITRATION}), puis une issue définitive : tranché par un administrateur ({@link #RESOLVED}) ou retiré par
 * son auteur ({@link #CLOSED}).
 *
 * <p>Toutes les transitions sont dans {@link #REGLES}, avec l'acteur qui peut la faire et le délai minimal, compté
 * depuis l'entrée dans le statut de départ ({@link Litige#debutDeLEtape()}). Ce qui n'y figure pas est interdit :
 * {@code StatutLitigeTest} vérifie les 75 triplets (départ, cible, acteur).
 *
 * <ul>
 *   <li>OPEN → MEDIATION : la partie mise en cause à tout moment ; l'auteur après
 *       {@link #DELAI_AVANT_MEDIATION_PAR_L_AUTEUR}, pour laisser à l'autre le temps de répondre ou de réparer ;</li>
 *   <li>OPEN → CLOSED : l'auteur retire son signalement ;</li>
 *   <li>MEDIATION → ARBITRATION : l'une ou l'autre partie, après {@link #DUREE_MINIMALE_DE_MEDIATION} ;</li>
 *   <li>MEDIATION → RESOLVED : un administrateur enregistre l'accord obtenu en médiation ;</li>
 *   <li>ARBITRATION → RESOLVED : un administrateur tranche.</li>
 * </ul>
 * Aucune décision sans médiation préalable, et aucun retrait unilatéral une fois Kartier saisi : la partie mise en
 * cause peut vouloir une décision.
 */
public enum StatutLitige {
    OPEN,
    MEDIATION,
    ARBITRATION,
    RESOLVED,
    CLOSED;

    /** Temps laissé à la partie mise en cause avant que l'auteur puisse saisir le médiateur. */
    public static final Duration DELAI_AVANT_MEDIATION_PAR_L_AUTEUR = Duration.ofHours(48);

    /** Temps laissé au médiateur avant qu'une partie puisse demander l'arbitrage. */
    public static final Duration DUREE_MINIMALE_DE_MEDIATION = Duration.ofHours(72);

    private static final List<Regle> REGLES = List.of(
        new Regle(OPEN, MEDIATION, ActeurLitige.AUTEUR, DELAI_AVANT_MEDIATION_PAR_L_AUTEUR),
        new Regle(OPEN, MEDIATION, ActeurLitige.DEFENDEUR, Duration.ZERO),
        new Regle(OPEN, CLOSED, ActeurLitige.AUTEUR, Duration.ZERO),
        new Regle(MEDIATION, ARBITRATION, ActeurLitige.AUTEUR, DUREE_MINIMALE_DE_MEDIATION),
        new Regle(MEDIATION, ARBITRATION, ActeurLitige.DEFENDEUR, DUREE_MINIMALE_DE_MEDIATION),
        new Regle(MEDIATION, RESOLVED, ActeurLitige.ADMINISTRATEUR, Duration.ZERO),
        new Regle(ARBITRATION, RESOLVED, ActeurLitige.ADMINISTRATEUR, Duration.ZERO));

    /** Libellé présentable dans un message à l'utilisateur (#28) : « ce litige est tranché ». */
    public String libelle() {
        return switch (this) {
            case OPEN -> "ouvert";
            case MEDIATION -> "en médiation";
            case ARBITRATION -> "en arbitrage";
            case RESOLVED -> "tranché";
            case CLOSED -> "retiré";
        };
    }

    /**
     * Délai minimal après lequel {@code acteur} peut faire passer un litige de ce statut à {@code cible}, compté
     * depuis l'entrée dans ce statut ; vide si cet acteur ne peut jamais faire cette transition.
     */
    public Optional<Duration> delaiAvant(StatutLitige cible, ActeurLitige acteur) {
        return REGLES.stream()
            .filter(regle -> regle.depart() == this && regle.cible() == cible && regle.acteur() == acteur)
            .map(Regle::delai)
            .findFirst();
    }

    /** Statuts atteignables depuis celui-ci, par au moins un acteur. */
    public Set<StatutLitige> suivantsPossibles() {
        Set<StatutLitige> suivants = EnumSet.noneOf(StatutLitige.class);
        REGLES.stream().filter(regle -> regle.depart() == this).forEach(regle -> suivants.add(regle.cible()));
        return Set.copyOf(suivants);
    }

    /** Palier suivant d'une escalade (signalement → médiation → arbitrage) ; vide au-delà de l'arbitrage. */
    public Optional<StatutLitige> etapeSuivante() {
        return switch (this) {
            case OPEN -> Optional.of(MEDIATION);
            case MEDIATION -> Optional.of(ARBITRATION);
            case ARBITRATION, RESOLVED, CLOSED -> Optional.empty();
        };
    }

    /** Ni tranché ni retiré : le litige bloque les fonds de la demande (#5). */
    public boolean estEnCours() {
        return switch (this) {
            case OPEN, MEDIATION, ARBITRATION -> true;
            case RESOLVED, CLOSED -> false;
        };
    }

    /**
     * Un litige non retiré occupe sa demande : il y en a au plus un par demande (index unique partiel
     * {@code ux_disputes_un_seul_non_retire_par_demande}, migration V19, à garder aligné sur cette méthode). Un litige
     * tranché l'occupe définitivement.
     */
    public boolean occupeLaDemande() {
        return switch (this) {
            case OPEN, MEDIATION, ARBITRATION, RESOLVED -> true;
            case CLOSED -> false;
        };
    }

    private record Regle(StatutLitige depart, StatutLitige cible, ActeurLitige acteur, Duration delai) {
    }
}

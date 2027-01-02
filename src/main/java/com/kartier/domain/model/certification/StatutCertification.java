package com.kartier.domain.model.certification;

/**
 * États du badge « Artisan Certifié Kartier » (#38) : demandé → en revue → certifié / refusé.
 *
 * <ul>
 *   <li>{@code NON_DEMANDEE} : aucune demande ; jamais enregistré en base (absence de ligne) ;</li>
 *   <li>{@code DEMANDEE} : le prestataire a déposé sa demande, elle attend l'administration ;</li>
 *   <li>{@code EN_REVUE} : un administrateur l'a prise en charge ; qui et quand sont conservés ;</li>
 *   <li>{@code CERTIFIEE} : le badge est attribué ;</li>
 *   <li>{@code REFUSEE} : refus motivé ; une nouvelle demande est possible après
 *       {@link Certification#DELAI_NOUVELLE_DEMANDE}.</li>
 * </ul>
 *
 * <p>{@code CERTIFIEE} est terminal : le retrait d'un badge attribué n'est pas dans le périmètre de #38 et relève
 * d'une issue à part (ADR 0017, dette déclarée). Les {@code switch} exhaustifs obligent à trancher pour tout nouvel
 * état (et à aligner la contrainte {@code ck_certification_statut} de V28).
 */
public enum StatutCertification {
    NON_DEMANDEE,
    DEMANDEE,
    EN_REVUE,
    CERTIFIEE,
    REFUSEE;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « ce dossier est en revue ». */
    public String libelle() {
        return switch (this) {
            case NON_DEMANDEE -> "sans demande";
            case DEMANDEE -> "demandé";
            case EN_REVUE -> "en revue";
            case CERTIFIEE -> "certifié";
            case REFUSEE -> "refusé";
        };
    }

    /**
     * Une demande ne part que de l'absence de demande ou d'un refus. Jamais pendant l'examen (l'administration en a
     * déjà une), jamais après la certification (le badge est acquis).
     */
    public boolean permetDemande() {
        return switch (this) {
            case NON_DEMANDEE, REFUSEE -> true;
            case DEMANDEE, EN_REVUE, CERTIFIEE -> false;
        };
    }

    /** Un administrateur ne prononce que ces états. La prise en revue n'en est pas un : elle n'est pas une décision. */
    public boolean estUneDecision() {
        return switch (this) {
            case CERTIFIEE, REFUSEE -> true;
            case NON_DEMANDEE, DEMANDEE, EN_REVUE -> false;
        };
    }

    /** Le dossier est dans la file de l'administration : déposé, ou déjà pris en revue. */
    public boolean attendUneDecision() {
        return switch (this) {
            case DEMANDEE, EN_REVUE -> true;
            case NON_DEMANDEE, CERTIFIEE, REFUSEE -> false;
        };
    }

    /** Un dossier enregistré en base a l'un de ces états : {@code NON_DEMANDEE} est l'absence de ligne. */
    public boolean estEnregistre() {
        return this != NON_DEMANDEE;
    }

    /** Seul un dossier certifié fait porter le badge au profil du prestataire. */
    public boolean porteLeBadge() {
        return this == CERTIFIEE;
    }
}

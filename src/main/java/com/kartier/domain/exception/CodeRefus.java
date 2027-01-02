package com.kartier.domain.exception;

/**
 * Code stable d'un refus du domaine (#28) : la raison d'un {@link RefusMetierException}, que les clients lisent pour réagir
 * ou traduire sans analyser le texte du message. Le nom de chaque constante fait partie du contrat de l'API : il ne se
 * renomme pas et ne se réutilise pas pour un autre sens. Un même code peut servir à plusieurs refus qui disent la même
 * chose (un litige en cours bloque l'ouverture d'un second litige comme la libération des fonds).
 *
 * <p>Le statut HTTP ne se lit pas ici : il dépend de la famille de l'exception ({@link AccesRefuseException},
 * {@link RessourceIntrouvableException}, {@link ConflitException}, {@link SaisieInvalideException}…), traduite par la
 * couche web. La liste complète des codes, avec leur statut, est publiée dans l'OpenAPI et dans l'ADR 0009.
 */
public enum CodeRefus {

    // --- Accès refusé -------------------------------------------------------------------------------------------------

    /**
     * L'appelant n'a pas le droit d'agir sur cette ressource : il n'y participe pas, son rôle ne le permet pas, ou elle
     * n'existe pas là où l'API ne distingue pas l'absence du refus (anti-énumération, #22, ADR 0007).
     */
    ACCES_REFUSE,
    /**
     * Le compte de l'appelant est désactivé : à la connexion (mot de passe correct), ou avec un jeton émis avant la
     * désactivation (#29). Le client déconnecte l'utilisateur.
     */
    COMPTE_DESACTIVE,

    // --- Ressource introuvable ----------------------------------------------------------------------------------------

    /** Aucune demande ne porte cet identifiant. */
    DEMANDE_INTROUVABLE,
    /** Aucun prestataire ne porte cet identifiant (compte inexistant ou d'un autre rôle). */
    PRESTATAIRE_INTROUVABLE,
    /** Aucun utilisateur ne porte cet identifiant. */
    UTILISATEUR_INTROUVABLE,
    /** Aucun quartier ne porte cet identifiant. */
    QUARTIER_INTROUVABLE,
    /** Aucun litige ne porte cet identifiant (lecture d'administration). */
    LITIGE_INTROUVABLE,
    /** Aucun séquestre sur cette demande : aucun devis n'y a été accepté. */
    SEQUESTRE_INTROUVABLE,
    /** Aucune pièce d'identité soumise par cet utilisateur. */
    DOSSIER_KYC_INTROUVABLE,
    /** Le message demandé n'est pas un message vocal. */
    MESSAGE_VOCAL_INTROUVABLE,
    /** Aucun dossier de badge pour ce prestataire : il n'en a jamais demandé (#38). */
    CERTIFICATION_INTROUVABLE,

    // --- Conflit avec l'état de la ressource ----------------------------------------------------------------------------

    /** Un compte existe déjà avec cette adresse e-mail. */
    COMPTE_EXISTANT,
    /** La demande ne peut pas passer du statut actuel au statut demandé. */
    TRANSITION_STATUT_INVALIDE,
    /** La demande n'est pas terminée. */
    DEMANDE_NON_TERMINEE,
    /** La demande n'a pas été acceptée par le prestataire (ouverte ou annulée). */
    DEMANDE_NON_ACCEPTEE,
    /** La demande est terminée ou annulée : elle n'accepte plus de devis. */
    DEMANDE_CLOSE,
    /** La demande n'a pas d'autre participant. */
    AUCUNE_AUTRE_PARTIE,
    /** Une autre requête a modifié la ressource entre sa lecture et l'enregistrement : la recharger avant de recommencer. */
    MODIFICATION_CONCURRENTE,
    /** Le suivi de position n'existe que pendant l'intervention (demande en cours). */
    SUIVI_HORS_INTERVENTION,
    /** Le devis a expiré. */
    DEVIS_EXPIRE,
    /** Le devis n'est plus en attente : déjà accepté, refusé ou remplacé. */
    DEVIS_CLOS,
    /** Un devis a déjà été accepté pour cette demande. */
    DEVIS_DEJA_ACCEPTE,
    /** L'appelant a déjà évalué cette demande. */
    EVALUATION_DEJA_SOUMISE,
    /** Le délai d'évaluation de la demande est écoulé. */
    DELAI_EVALUATION_DEPASSE,
    /** Une pièce d'identité est en cours d'examen. */
    KYC_EN_COURS_D_EXAMEN,
    /** L'identité est déjà vérifiée. */
    IDENTITE_DEJA_VERIFIEE,
    /** Le dossier d'identité a déjà été validé ou refusé. */
    DOSSIER_KYC_DEJA_DECIDE,
    /** Le délai de signalement d'un litige est écoulé. */
    DELAI_DE_SIGNALEMENT_DEPASSE,
    /** Un litige est en cours sur la demande. */
    LITIGE_EN_COURS,
    /** Un litige a déjà été tranché sur la demande : la décision est définitive. */
    LITIGE_DEJA_TRANCHE,
    /** L'auteur a déjà retiré un litige sur cette demande : le retrait est définitif. */
    DESISTEMENT_DEFINITIF,
    /** Le litige ne peut pas passer à l'étape demandée depuis son étape actuelle. */
    TRANSITION_LITIGE_IMPOSSIBLE,
    /** L'étape suivante du litige existe, mais son délai minimal n'est pas écoulé. */
    DELAI_NON_ECOULE,
    /** Aucun paiement n'a été reçu pour cette demande. */
    PAIEMENT_NON_RECU,
    /** Les fonds de cette demande ont déjà été réglés. */
    FONDS_DEJA_REGLES,
    /** Un litige a été tranché : les fonds suivent sa décision, et elle seule. */
    DECISION_A_APPLIQUER,
    /** Le montant reçu n'est pas celui du devis accepté. */
    MONTANT_NON_CONFORME,
    /** Un paiement est déjà enregistré pour ce séquestre, ou cette référence sert déjà. */
    ENCAISSEMENT_EN_DOUBLE,
    /** La demande a déjà un séquestre. */
    SEQUESTRE_EXISTANT,
    /** Le prestataire ne remplit pas tous les critères du badge : le refus les énumère (#38). */
    CRITERES_CERTIFICATION_NON_REMPLIS,
    /** Une demande de badge est en cours d'examen. */
    CERTIFICATION_EN_COURS,
    /** Le badge est déjà attribué. */
    DEJA_CERTIFIE,
    /** Le délai qui suit un refus de badge n'est pas écoulé : la date est dans le message. */
    NOUVELLE_DEMANDE_TROP_TOT,
    /** Le dossier de badge ne peut pas passer à l'état demandé depuis son état actuel. */
    TRANSITION_CERTIFICATION_IMPOSSIBLE,
    /** La session de consultation vidéo ne peut pas passer à l'état demandé depuis son état actuel (#40). */
    TRANSITION_SESSION_VIDEO_IMPOSSIBLE,
    /** La session de consultation vidéo est terminée ou refusée : plus aucun signal n'y circule. */
    SESSION_VIDEO_CLOSE,
    /** La proposition de consultation vidéo est restée sans réponse au-delà du délai. */
    SESSION_VIDEO_EXPIREE,
    /** Une consultation vidéo est déjà ouverte sur cette demande : une seule à la fois. */
    SESSION_VIDEO_DEJA_OUVERTE,
    /** La demande est terminée ou annulée : une consultation vidéo n'y a plus d'objet (#40). */
    DEMANDE_CLOSE_POUR_CONSULTATION,
    /** La demande n'a pas encore de prestataire : il n'y a personne à inviter en consultation (#40). */
    AUCUN_AUTRE_PARTICIPANT_A_CONSULTER,

    // --- Saisie invalide ----------------------------------------------------------------------------------------------

    /** Rôle demandé à l'inscription qui n'est pas ouvert aux visiteurs. */
    ROLE_INSCRIPTION_INTERDIT,
    /** Montant ou description d'un devis refusé. */
    DEVIS_INVALIDE,
    /** Note ou commentaire d'une évaluation refusé. */
    EVALUATION_INVALIDE,
    /** Motif, description, motivation ou décision d'un litige refusé. */
    LITIGE_INVALIDE,
    /** Décision d'un administrateur sur une pièce d'identité refusée. */
    DECISION_KYC_INVALIDE,
    /** Action d'un administrateur sur un dossier de badge refusée (cible ou motif, #38). */
    DECISION_CERTIFICATION_INVALIDE,
    /** Réponse à une proposition de consultation vidéo hors « rejoindre » ou « décliner » (#40). */
    REPONSE_SESSION_VIDEO_INVALIDE,
    /** Pièce d'identité vide ou d'un format non accepté. */
    DOCUMENT_KYC_INVALIDE,
    /** Message vocal vide, d'un format non accepté, illisible ou trop long. */
    MESSAGE_VOCAL_INVALIDE,
    /** Latitude ou longitude qui ne désigne aucun point de la Terre. */
    COORDONNEES_INVALIDES,
    /** Rayon de recherche inutilisable. */
    RAYON_RECHERCHE_INVALIDE,
    /** Tarif d'un service qui n'est pas un nombre entier de francs CFA dans les bornes acceptées (#33). */
    TARIF_INVALIDE,
    /** Période hors des valeurs acceptées. */
    PERIODE_INVALIDE,
    /** Plage de cohortes refusée. */
    PLAGE_COHORTES_INVALIDE,
    /** Le quartier désigné dans la saisie n'existe pas. */
    QUARTIER_INCONNU,
    /**
     * Lecture d'une liste refusée (#32, ADR 0013) : taille de page hors bornes, curseur illisible, ou ancien numéro de page
     * qui n'est plus pris en charge. Reprendre la lecture sans curseur.
     */
    PAGINATION_INVALIDE,

    // --- Taille, fréquence, authentification ---------------------------------------------------------------------------

    /** Pièce d'identité au-delà de la taille maximale. */
    DOCUMENT_KYC_TROP_VOLUMINEUX,
    /** Message vocal au-delà de la taille maximale. */
    MESSAGE_VOCAL_TROP_VOLUMINEUX,
    /** Positions d'une même demande trop rapprochées : réessayer après l'attente indiquée. */
    PUBLICATION_TROP_FREQUENTE,
    /** Adresse e-mail ou mot de passe incorrect. */
    IDENTIFIANTS_INVALIDES,
    /** Trop d'échecs de connexion pour cette adresse IP ou ce compte (#35) : réessayer après l'attente indiquée. */
    TROP_DE_TENTATIVES_CONNEXION,
    /**
     * Jeton authentique et non expiré qui ne décrit plus le compte : réactivé ou désactivé depuis l'émission, autre rôle,
     * compte inconnu, jeton antérieur à #29. Le client se reconnecte.
     */
    SESSION_REVOQUEE
}

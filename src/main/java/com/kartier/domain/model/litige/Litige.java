package com.kartier.domain.model.litige;

import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitLitigeException.Motif;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Litige ouvert par un participant d'une demande contre l'autre (#9), en trois paliers : signalement
 * ({@link StatutLitige#OPEN}), médiation, arbitrage ; puis tranché par un administrateur ou retiré par son auteur.
 *
 * <p>Règles portées ici :
 * <ul>
 *   <li><b>ouverture</b> : par le client ou le prestataire de la demande, jamais un tiers ; sur une demande acceptée,
 *       en cours ou terminée depuis moins de {@link #DELAI_DE_SIGNALEMENT} (la clôture d'une demande est sa dernière
 *       mise à jour, fiable puisque TERMINEE est définitif : même référence que la revue en double aveugle, #7) ;</li>
 *   <li>au plus un litige non retiré par demande, et plus aucun après une décision ; le retrait est définitif pour
 *       son auteur, l'autre partie gardant le droit d'ouvrir le sien ;</li>
 *   <li><b>motif</b> propre à la partie qui l'invoque ({@link MotifLitige#ouvrablePar}), <b>description</b> de
 *       {@value #DESCRIPTION_LONGUEUR_MIN} à {@value #DESCRIPTION_LONGUEUR_MAX} caractères ;</li>
 *   <li><b>transitions</b> : celles de {@link StatutLitige}, avec leur acteur et leur délai.</li>
 * </ul>
 * Contrôles dans cet ordre : accès (403, sans rien révéler à un tiers), état (409), saisie (400).
 *
 * <p>Toute décision dépend d'un instant {@code maintenant} fourni par l'appelant (l'horloge de l'application) ;
 * les dates enregistrées sont tronquées à la microseconde, précision de PostgreSQL. Instances immuables : chaque
 * transition renvoie un nouveau litige.
 */
public final class Litige {

    /** Délai, après la clôture d'une demande terminée, pendant lequel un litige peut encore être ouvert. */
    public static final Duration DELAI_DE_SIGNALEMENT = Duration.ofDays(7);
    public static final int DESCRIPTION_LONGUEUR_MIN = 20;
    /** Même longueur que la description d'une demande ou d'un devis. */
    public static final int DESCRIPTION_LONGUEUR_MAX = 1000;

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRENCH);

    private final UUID id;
    private final UUID demandeId;
    private final UUID auteurId;
    private final ParticipantDemande roleAuteur;
    private final MotifLitige motif;
    private final String description;
    private final StatutLitige statut;
    private final LocalDateTime ouvertLe;
    private final LocalDateTime mediationLe;
    private final ActeurLitige mediationDemandeePar;
    private final LocalDateTime arbitrageLe;
    private final ActeurLitige arbitrageDemandePar;
    private final LocalDateTime closLe;
    private final DecisionLitige decision;

    private Litige(Builder b) {
        this.id = b.id;
        this.demandeId = b.demandeId;
        this.auteurId = b.auteurId;
        this.roleAuteur = b.roleAuteur;
        this.motif = b.motif;
        this.description = b.description;
        this.statut = b.statut;
        this.ouvertLe = b.ouvertLe;
        this.mediationLe = b.mediationLe;
        this.mediationDemandeePar = b.mediationDemandeePar;
        this.arbitrageLe = b.arbitrageLe;
        this.arbitrageDemandePar = b.arbitrageDemandePar;
        this.closLe = b.closLe;
        this.decision = b.decision;
    }

    /**
     * Nouveau litige {@link StatutLitige#OPEN} de {@code auteurId} sur {@code demande}, sans identifiant (attribué à
     * l'enregistrement).
     *
     * @param litigesDeLaDemande tous les litiges déjà enregistrés sur la demande, retirés compris
     * @throws AccesLitigeRefuseException si l'auteur ne participe pas à la demande
     * @throws ConflitLitigeException     si la demande n'est pas contestable (non acceptée, délai écoulé, sans autre
     *                                    partie) ou si ses litiges l'interdisent
     * @throws LitigeInvalideException    si le motif ou la description sont invalides
     */
    public static Litige ouvrir(Demande demande, List<Litige> litigesDeLaDemande, UUID auteurId, MotifLitige motif,
                                String description, LocalDateTime maintenant) {
        Objects.requireNonNull(maintenant, "maintenant");
        ParticipantDemande role = demande.participant(auteurId)
            .orElseThrow(AccesLitigeRefuseException::demandeInaccessible);
        for (Litige existant : litigesDeLaDemande) {
            existant.exigerSaDemande(demande);
        }
        exigerDemandeContestable(demande, maintenant);
        if (autrePartie(demande, role).isEmpty()) {
            throw new ConflitLitigeException(Motif.AUCUNE_AUTRE_PARTIE, "Cette demande n'a pas d'autre participant");
        }
        exigerDemandeLibre(litigesDeLaDemande, auteurId);
        if (motif == null) {
            throw new LitigeInvalideException("Le motif du litige est obligatoire");
        }
        if (!motif.ouvrablePar(role)) {
            throw new LitigeInvalideException("Le motif « " + motif.libelle() + " » ne peut pas être invoqué par le "
                + role.name().toLowerCase(Locale.ROOT));
        }
        String descriptionNette = Textes.valide(description, "La description du litige", DESCRIPTION_LONGUEUR_MIN,
            DESCRIPTION_LONGUEUR_MAX);

        return builder()
            .demandeId(demande.getId())
            .auteurId(auteurId)
            .roleAuteur(role)
            .motif(motif)
            .description(descriptionNette)
            .statut(StatutLitige.OPEN)
            .ouvertLe(horodatage(maintenant))
            .build();
    }

    /**
     * Passage au palier suivant ({@link StatutLitige#etapeSuivante()}) à la demande d'une partie.
     *
     * @throws AccesLitigeRefuseException si l'utilisateur ne participe pas à la demande du litige
     * @throws ConflitLitigeException     s'il n'y a plus de palier, ou si le délai de l'acteur n'est pas écoulé
     */
    public Litige escalader(Demande demande, UUID acteurId, LocalDateTime maintenant) {
        ActeurLitige acteur = acteurDe(demande, acteurId).orElseThrow(AccesLitigeRefuseException::litigeInaccessible);
        StatutLitige cible = statut.etapeSuivante().orElseThrow(() -> new ConflitLitigeException(
            Motif.TRANSITION_IMPOSSIBLE, "Ce litige est " + statut.libelle() + " : il n'a plus d'étape suivante"));
        exigerTransition(cible, acteur, maintenant, "escalader ce litige");
        LocalDateTime horodatage = horodatage(maintenant);
        Builder suite = toBuilder().statut(cible);
        return switch (cible) {
            case MEDIATION -> suite.mediationLe(horodatage).mediationDemandeePar(acteur).build();
            case ARBITRATION -> suite.arbitrageLe(horodatage).arbitrageDemandePar(acteur).build();
            case OPEN, RESOLVED, CLOSED -> throw new IllegalStateException("Escalade vers " + cible);
        };
    }

    /**
     * Retrait du litige par son auteur, tant que Kartier n'est pas saisi : {@link StatutLitige#CLOSED}, sans décision.
     *
     * @throws AccesLitigeRefuseException si l'utilisateur ne participe pas à la demande, ou n'est pas l'auteur
     * @throws ConflitLitigeException     si le litige n'est plus au stade du signalement
     */
    public Litige retirer(Demande demande, UUID acteurId, LocalDateTime maintenant) {
        ActeurLitige acteur = acteurDe(demande, acteurId).orElseThrow(AccesLitigeRefuseException::litigeInaccessible);
        exigerTransition(StatutLitige.CLOSED, acteur, maintenant, "retirer ce litige");
        return toBuilder().statut(StatutLitige.CLOSED).closLe(horodatage(maintenant)).build();
    }

    /**
     * Décision de l'administrateur {@code adminId}, dont l'appelant a vérifié le rôle : accord constaté en médiation,
     * ou arbitrage. Le litige devient {@link StatutLitige#RESOLVED}.
     *
     * @throws ConflitLitigeException  si le litige n'est ni en médiation ni en arbitrage (contrôlé avant la saisie)
     * @throws LitigeInvalideException si la décision est incomplète ou ambiguë ({@link DecisionLitige#prononcer})
     */
    public Litige resoudre(BeneficiaireDecision enFaveurDe, Integer partPrestatairePourcent, String motivation,
                           UUID adminId, LocalDateTime maintenant) {
        exigerTransition(StatutLitige.RESOLVED, ActeurLitige.ADMINISTRATEUR, maintenant, "trancher ce litige");
        DecisionLitige prononcee = DecisionLitige.prononcer(enFaveurDe, partPrestatairePourcent, motivation, adminId, maintenant);
        return toBuilder().statut(StatutLitige.RESOLVED).closLe(prononcee.decideeLe()).decision(prononcee).build();
    }

    /** Rôle de {@code userId} dans ce litige : son auteur, l'autre participant de la demande, ou rien. */
    public Optional<ActeurLitige> acteurDe(Demande demande, UUID userId) {
        exigerSaDemande(demande);
        if (userId == null) {
            return Optional.empty();
        }
        if (userId.equals(auteurId)) {
            return Optional.of(ActeurLitige.AUTEUR);
        }
        return demande.participant(userId).map(participant -> ActeurLitige.DEFENDEUR);
    }

    /** La partie mise en cause : l'autre participant de la demande, s'il existe encore. */
    public Optional<UUID> defendeurId(Demande demande) {
        exigerSaDemande(demande);
        return autrePartie(demande, roleAuteur);
    }

    /** Instant à partir duquel {@code acteur} peut escalader ce litige ; vide s'il ne le peut pas, ou plus. */
    public Optional<LocalDateTime> escaladePossibleLe(ActeurLitige acteur) {
        return statut.etapeSuivante()
            .flatMap(cible -> statut.delaiAvant(cible, acteur))
            .map(delai -> debutDeLEtape().plus(delai));
    }

    /** Entrée dans le statut actuel : point de départ des délais de {@link StatutLitige}. */
    public LocalDateTime debutDeLEtape() {
        return switch (statut) {
            case OPEN -> ouvertLe;
            case MEDIATION -> mediationLe;
            case ARBITRATION -> arbitrageLe;
            case RESOLVED, CLOSED -> closLe;
        };
    }

    /** Palier auquel un litige tranché l'a été : MEDIATION (accord des parties) ou ARBITRATION ; vide sinon. */
    public Optional<StatutLitige> etapeDeLaDecision() {
        if (statut != StatutLitige.RESOLVED) {
            return Optional.empty();
        }
        return Optional.of(arbitrageLe != null ? StatutLitige.ARBITRATION : StatutLitige.MEDIATION);
    }

    /**
     * Instant jusqu'auquel (exclu) un litige peut être ouvert sur une demande terminée : sa clôture plus
     * {@link #DELAI_DE_SIGNALEMENT}. Vide pour une demande qui n'est pas terminée.
     */
    public static Optional<LocalDateTime> finDuDelaiDeSignalement(Demande demande) {
        if (demande.getStatut() != StatutDemande.TERMINEE) {
            return Optional.empty();
        }
        if (demande.getUpdatedAt() == null) {
            throw new IllegalStateException("Demande terminée " + demande.getId() + " sans date de clôture");
        }
        return Optional.of(demande.getUpdatedAt().plus(DELAI_DE_SIGNALEMENT));
    }

    private void exigerTransition(StatutLitige cible, ActeurLitige acteur, LocalDateTime maintenant, String action) {
        Objects.requireNonNull(maintenant, "maintenant");
        if (!statut.suivantsPossibles().contains(cible)) {
            throw transitionImpossible(cible);
        }
        Duration delai = statut.delaiAvant(cible, acteur)
            .orElseThrow(() -> AccesLitigeRefuseException.actionReservee(acteur, action));
        LocalDateTime possibleDes = debutDeLEtape().plus(delai);
        if (maintenant.isBefore(possibleDes)) {
            throw new ConflitLitigeException(Motif.DELAI_NON_ECOULE,
                "Vous pourrez " + action + " à partir du " + FORMAT_DATE.format(possibleDes));
        }
    }

    private ConflitLitigeException transitionImpossible(StatutLitige cible) {
        String raison = switch (statut) {
            case OPEN -> "la médiation doit d'abord être demandée";
            case MEDIATION, ARBITRATION -> "Kartier est saisi, seul un administrateur peut désormais le clore";
            case RESOLVED -> "il a été tranché, la décision est définitive";
            case CLOSED -> "il a été retiré par son auteur";
        };
        return new ConflitLitigeException(Motif.TRANSITION_IMPOSSIBLE,
            "Ce litige ne peut pas passer de l'étape « " + statut.libelle() + " » à l'étape « " + cible.libelle()
                + " » : " + raison);
    }

    private void exigerSaDemande(Demande demande) {
        if (!Objects.equals(demande.getId(), demandeId)) {
            throw new IllegalArgumentException("La demande " + demande.getId() + " n'est pas celle du litige " + id);
        }
    }

    /**
     * Seule une prestation acceptée se conteste : en cours, ou terminée depuis moins de {@link #DELAI_DE_SIGNALEMENT}.
     * Le {@code switch} exhaustif oblige à trancher pour tout nouveau statut de demande.
     */
    private static void exigerDemandeContestable(Demande demande, LocalDateTime maintenant) {
        switch (demande.getStatut()) {
            case EN_COURS -> { }
            case TERMINEE -> {
                LocalDateTime fin = finDuDelaiDeSignalement(demande).orElseThrow();
                if (!maintenant.isBefore(fin)) {
                    throw new ConflitLitigeException(Motif.DELAI_DE_SIGNALEMENT_DEPASSE,
                        "Le délai de signalement de cette demande a expiré le " + FORMAT_DATE.format(fin)
                            + " (" + DELAI_DE_SIGNALEMENT.toDays() + " jours après sa clôture)");
                }
            }
            case OUVERTE, ANNULEE -> throw new ConflitLitigeException(Motif.DEMANDE_NON_ACCEPTEE,
                "Seule une demande acceptée, en cours ou terminée, peut faire l'objet d'un litige : cette demande est "
                    + demande.getStatut().libelle());
        }
    }

    private static void exigerDemandeLibre(List<Litige> litigesDeLaDemande, UUID auteurId) {
        for (Litige existant : litigesDeLaDemande) {
            if (existant.statut.occupeLaDemande()) {
                throw existant.statut.estEnCours()
                    ? new ConflitLitigeException(Motif.LITIGE_EN_COURS, "Un litige est déjà en cours sur cette demande")
                    : new ConflitLitigeException(Motif.LITIGE_DEJA_TRANCHE,
                        "Un litige a déjà été tranché sur cette demande : la décision est définitive");
            }
        }
        if (litigesDeLaDemande.stream().anyMatch(existant -> existant.auteurId.equals(auteurId))) {
            throw new ConflitLitigeException(Motif.DESISTEMENT_DEFINITIF,
                "Vous avez retiré votre litige sur cette demande : le retrait est définitif");
        }
    }

    /** L'autre participant de la demande ; vide s'il n'existe plus, ou si le client est aussi le prestataire. */
    private static Optional<UUID> autrePartie(Demande demande, ParticipantDemande role) {
        UUID moi = role == ParticipantDemande.CLIENT ? demande.getClientId() : demande.getPrestataireId();
        UUID autre = role == ParticipantDemande.CLIENT ? demande.getPrestataireId() : demande.getClientId();
        return Optional.ofNullable(autre).filter(identifiant -> !identifiant.equals(moi));
    }

    /** Précision de stockage commune à la JVM et à PostgreSQL : ce qui est renvoyé est ce qui sera relu. */
    private static LocalDateTime horodatage(LocalDateTime maintenant) {
        return maintenant.truncatedTo(ChronoUnit.MICROS);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builder pré-rempli avec une copie de tous les champs ({@code LitigeTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .demandeId(demandeId)
            .auteurId(auteurId)
            .roleAuteur(roleAuteur)
            .motif(motif)
            .description(description)
            .statut(statut)
            .ouvertLe(ouvertLe)
            .mediationLe(mediationLe)
            .mediationDemandeePar(mediationDemandeePar)
            .arbitrageLe(arbitrageLe)
            .arbitrageDemandePar(arbitrageDemandePar)
            .closLe(closLe)
            .decision(decision);
    }

    public UUID getId()                           { return id; }
    public UUID getDemandeId()                    { return demandeId; }
    public UUID getAuteurId()                     { return auteurId; }
    public ParticipantDemande getRoleAuteur()     { return roleAuteur; }
    public MotifLitige getMotif()                 { return motif; }
    public String getDescription()                { return description; }
    public StatutLitige getStatut()               { return statut; }
    public LocalDateTime getOuvertLe()            { return ouvertLe; }
    public LocalDateTime getMediationLe()         { return mediationLe; }
    public ActeurLitige getMediationDemandeePar() { return mediationDemandeePar; }
    public LocalDateTime getArbitrageLe()         { return arbitrageLe; }
    public ActeurLitige getArbitrageDemandePar()  { return arbitrageDemandePar; }
    public LocalDateTime getClosLe()              { return closLe; }
    public Optional<DecisionLitige> getDecision() { return Optional.ofNullable(decision); }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : un litige enregistré reste lisible même si une règle
     * change plus tard. La cohérence d'un litige enregistré est garantie par les contraintes de V19.
     */
    public static final class Builder {
        private UUID id;
        private UUID demandeId;
        private UUID auteurId;
        private ParticipantDemande roleAuteur;
        private MotifLitige motif;
        private String description;
        private StatutLitige statut;
        private LocalDateTime ouvertLe;
        private LocalDateTime mediationLe;
        private ActeurLitige mediationDemandeePar;
        private LocalDateTime arbitrageLe;
        private ActeurLitige arbitrageDemandePar;
        private LocalDateTime closLe;
        private DecisionLitige decision;

        private Builder() {
        }

        public Builder id(UUID id)                              { this.id = id; return this; }
        public Builder demandeId(UUID demandeId)                { this.demandeId = demandeId; return this; }
        public Builder auteurId(UUID auteurId)                  { this.auteurId = auteurId; return this; }
        public Builder roleAuteur(ParticipantDemande role)      { this.roleAuteur = role; return this; }
        public Builder motif(MotifLitige motif)                 { this.motif = motif; return this; }
        public Builder description(String description)          { this.description = description; return this; }
        public Builder statut(StatutLitige statut)              { this.statut = statut; return this; }
        public Builder ouvertLe(LocalDateTime t)                { this.ouvertLe = t; return this; }
        public Builder mediationLe(LocalDateTime t)             { this.mediationLe = t; return this; }
        public Builder mediationDemandeePar(ActeurLitige a)     { this.mediationDemandeePar = a; return this; }
        public Builder arbitrageLe(LocalDateTime t)             { this.arbitrageLe = t; return this; }
        public Builder arbitrageDemandePar(ActeurLitige a)      { this.arbitrageDemandePar = a; return this; }
        public Builder closLe(LocalDateTime t)                  { this.closLe = t; return this; }
        public Builder decision(DecisionLitige decision)        { this.decision = decision; return this; }

        public Litige build() {
            return new Litige(this);
        }
    }
}

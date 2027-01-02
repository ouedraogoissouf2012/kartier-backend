package com.kartier.domain.model.certification;

import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.exception.DecisionCertificationInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Dossier du badge « Artisan Certifié Kartier » d'un prestataire (#38, ADR 0017) : sa demande, sa prise en revue et
 * la décision d'un administrateur.
 *
 * <p>Transitions :
 * <ul>
 *   <li>NON_DEMANDEE ou REFUSEE → DEMANDEE : {@link #demander} par le prestataire, s'il remplit tous les
 *       {@link CritereCertification} et, après un refus, une fois {@link #DELAI_NOUVELLE_DEMANDE} écoulé ; une
 *       nouvelle demande efface la décision précédente ;</li>
 *   <li>DEMANDEE → EN_REVUE : un administrateur prend le dossier en charge
 *       ({@link #appliquerDecisionAdmin} avec {@code EN_REVUE}) ;</li>
 *   <li>DEMANDEE ou EN_REVUE → CERTIFIEE / REFUSEE : sa décision, un refus exigeant un motif. La revue n'est pas un
 *       passage obligé : un dossier manifeste se tranche directement.</li>
 * </ul>
 * Toute autre transition est refusée ({@link ConflitCertificationException}). Instances immuables : chaque
 * transition renvoie un nouveau dossier.
 *
 * <p>Les critères sont contrôlés au dépôt de la demande, jamais à la décision : l'administrateur tranche sur le
 * dossier qu'il a sous les yeux, et une note qui baisse entre le dépôt et l'examen ne retire pas au prestataire
 * une demande déjà déposée. C'est un choix, consigné dans l'ADR 0017.
 */
public final class Certification {

    /** Le motif est repris dans la notification au prestataire (500 caractères au plus, V11) : il doit y tenir. */
    public static final int MOTIF_LONGUEUR_MAX = 400;

    /**
     * Délai avant une nouvelle demande, après un refus. Sans lui, un prestataire refusé pourrait redéposer aussitôt
     * et occuper indéfiniment la file d'examen ; avec lui, une demande refusée se retravaille avant de revenir.
     */
    public static final Duration DELAI_NOUVELLE_DEMANDE = Duration.ofDays(30);

    private final UUID prestataireId;
    private final StatutCertification statut;
    private final LocalDateTime demandeeLe;
    private final LocalDateTime priseEnRevueLe;
    private final UUID priseEnRevuePar;
    private final LocalDateTime decideeLe;
    private final UUID decideePar;
    private final String motifRefus;

    private Certification(Builder b) {
        this.prestataireId = b.prestataireId;
        this.statut = b.statut;
        this.demandeeLe = b.demandeeLe;
        this.priseEnRevueLe = b.priseEnRevueLe;
        this.priseEnRevuePar = b.priseEnRevuePar;
        this.decideeLe = b.decideeLe;
        this.decideePar = b.decideePar;
        this.motifRefus = b.motifRefus;
    }

    /** Dossier d'un prestataire qui n'a jamais demandé le badge : il n'existe pas en base. */
    public static Certification nonDemandee(UUID prestataireId) {
        return builder()
            .prestataireId(Objects.requireNonNull(prestataireId, "prestataireId"))
            .statut(StatutCertification.NON_DEMANDEE)
            .build();
    }

    /**
     * Dépôt (ou nouveau dépôt après refus) d'une demande de badge.
     *
     * @throws ConflitCertificationException si un examen est en cours, si le badge est déjà acquis, si le délai qui
     *                                       suit un refus n'est pas écoulé, ou si un critère manque
     */
    public Certification demander(Eligibilite eligibilite, LocalDateTime maintenant) {
        Objects.requireNonNull(eligibilite, "eligibilite");
        exigerDemandePossible(maintenant);
        if (!eligibilite.complete()) {
            throw ConflitCertificationException.criteresNonRemplis(eligibilite.manquants());
        }
        return toBuilder()
            .statut(StatutCertification.DEMANDEE)
            .demandeeLe(horodatage(maintenant))
            .priseEnRevueLe(null)
            .priseEnRevuePar(null)
            .decideeLe(null)
            .decideePar(null)
            .motifRefus(null)
            .build();
    }

    /**
     * Refuse une demande impossible dans l'état actuel, sans regarder les critères : l'état du dossier prime, pour
     * que le message dise la vraie raison (« votre demande est en cours d'examen » plutôt que la liste des critères).
     *
     * @throws ConflitCertificationException pendant l'examen, après certification, ou avant la fin du délai
     */
    public void exigerDemandePossible(LocalDateTime maintenant) {
        Objects.requireNonNull(maintenant, "maintenant");
        if (!statut.permetDemande()) {
            throw switch (statut) {
                case DEMANDEE, EN_REVUE -> ConflitCertificationException.examenEnCours();
                case CERTIFIEE -> ConflitCertificationException.dejaCertifie();
                case NON_DEMANDEE, REFUSEE ->
                    new IllegalStateException("statut qui permet la demande : " + statut);
            };
        }
        Optional<LocalDateTime> possibleLe = prochaineDemandePossibleLe();
        if (possibleLe.isPresent() && horodatage(maintenant).isBefore(possibleLe.get())) {
            throw ConflitCertificationException.nouvelleDemandeTropTot(possibleLe.get());
        }
    }

    /**
     * Prise en revue ou décision d'un administrateur, selon {@code cible}. Une seule méthode, parce que l'API n'a
     * qu'un point d'entrée ({@code PUT .../certification}) et que les trois actions partagent les mêmes contrôles
     * d'état : la couche web n'a rien à arbitrer.
     *
     * <p>Contrôles dans cet ordre : la cible relève bien d'un administrateur (400), le dossier l'admet (409), puis
     * le motif (400).
     *
     * @param cible   EN_REVUE, CERTIFIEE ou REFUSEE
     * @param adminId administrateur authentifié, conservé dans le dossier et dans l'historique
     * @param motif   motif du refus ; obligatoire pour REFUSEE, interdit ailleurs
     * @throws DecisionCertificationInvalideException si la cible n'est pas de son ressort, ou si le motif est absent,
     *                                                superflu, trop long, ou porte un caractère de contrôle
     * @throws ConflitCertificationException          si le dossier n'admet pas cette transition
     */
    public Certification appliquerDecisionAdmin(StatutCertification cible, UUID adminId, String motif,
                                                LocalDateTime maintenant) {
        if (cible == null || !(cible == StatutCertification.EN_REVUE || cible.estUneDecision())) {
            throw DecisionCertificationInvalideException.cibleAttendue();
        }
        Objects.requireNonNull(adminId, "adminId");
        return cible == StatutCertification.EN_REVUE
            ? prendreEnRevue(adminId, motif, maintenant)
            : decider(cible, adminId, motif, maintenant);
    }

    private Certification prendreEnRevue(UUID adminId, String motif, LocalDateTime maintenant) {
        if (statut != StatutCertification.DEMANDEE) {
            throw ConflitCertificationException.transitionImpossible(statut, StatutCertification.EN_REVUE);
        }
        exigerAucunMotif(motif);
        return toBuilder()
            .statut(StatutCertification.EN_REVUE)
            .priseEnRevueLe(horodatage(maintenant))
            .priseEnRevuePar(adminId)
            .build();
    }

    private Certification decider(StatutCertification decision, UUID adminId, String motif, LocalDateTime maintenant) {
        if (!statut.attendUneDecision()) {
            throw ConflitCertificationException.transitionImpossible(statut, decision);
        }
        String motifNet = motif == null ? "" : motif.strip();
        if (decision == StatutCertification.CERTIFIEE) {
            exigerAucunMotif(motif);
        }
        return toBuilder()
            .statut(decision)
            .decideeLe(horodatage(maintenant))
            .decideePar(adminId)
            .motifRefus(decision == StatutCertification.REFUSEE ? motifDeRefusValide(motifNet) : null)
            .build();
    }

    /**
     * L'état courant, projeté en ligne d'historique : l'auteur, la date et le motif sont ceux que porte déjà le
     * dossier, ce qui rend impossible de journaliser autre chose que ce qui a eu lieu.
     *
     * @throws IllegalStateException sur un dossier sans demande : rien ne s'est produit
     */
    public EvenementCertification evenementCourant() {
        return switch (statut) {
            case NON_DEMANDEE -> throw new IllegalStateException("Aucune action à journaliser : dossier sans demande");
            case DEMANDEE -> new EvenementCertification(prestataireId, statut, prestataireId, null, demandeeLe);
            case EN_REVUE -> new EvenementCertification(prestataireId, statut, priseEnRevuePar, null, priseEnRevueLe);
            case CERTIFIEE -> new EvenementCertification(prestataireId, statut, decideePar, null, decideeLe);
            case REFUSEE -> new EvenementCertification(prestataireId, statut, decideePar, motifRefus, decideeLe);
        };
    }

    /**
     * Date à partir de laquelle une nouvelle demande est possible ; vide s'il n'y a pas eu de refus (aucune attente)
     * ou si l'état ne permet de toute façon pas de redemander.
     */
    public Optional<LocalDateTime> prochaineDemandePossibleLe() {
        if (statut != StatutCertification.REFUSEE || decideeLe == null) {
            return Optional.empty();
        }
        return Optional.of(decideeLe.plus(DELAI_NOUVELLE_DEMANDE));
    }

    /** Le prestataire porte le badge. */
    public boolean porteLeBadge() {
        return statut.porteLeBadge();
    }

    private static void exigerAucunMotif(String motif) {
        if (motif != null && !motif.isBlank()) {
            throw DecisionCertificationInvalideException.motifReserveAuRefus();
        }
    }

    private static String motifDeRefusValide(String motifNet) {
        if (motifNet.isEmpty()) {
            throw DecisionCertificationInvalideException.motifObligatoire();
        }
        if (motifNet.chars().anyMatch(Certification::estUnCaractereDeControleInterdit)) {
            throw DecisionCertificationInvalideException.motifAvecCaractereDeControle();
        }
        if (motifNet.length() > MOTIF_LONGUEUR_MAX) {
            throw DecisionCertificationInvalideException.motifTropLong(motifNet.length());
        }
        return motifNet;
    }

    /**
     * Caractères de contrôle refusés, sauf la mise en forme d'un texte (saut de ligne, retour chariot, tabulation) :
     * PostgreSQL refuse l'octet nul, et le motif est affiché au prestataire.
     */
    private static boolean estUnCaractereDeControleInterdit(int caractere) {
        return Character.isISOControl(caractere) && caractere != '\n' && caractere != '\r' && caractere != '\t';
    }

    /** Précision de stockage commune à la JVM et à PostgreSQL : ce qui est renvoyé est ce qui sera relu. */
    private static LocalDateTime horodatage(LocalDateTime maintenant) {
        return Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builder pré-rempli avec une copie de tous les champs ({@code CertificationTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .prestataireId(prestataireId)
            .statut(statut)
            .demandeeLe(demandeeLe)
            .priseEnRevueLe(priseEnRevueLe)
            .priseEnRevuePar(priseEnRevuePar)
            .decideeLe(decideeLe)
            .decideePar(decideePar)
            .motifRefus(motifRefus);
    }

    public UUID getPrestataireId()              { return prestataireId; }
    public StatutCertification getStatut()      { return statut; }
    public LocalDateTime getDemandeeLe()        { return demandeeLe; }
    public LocalDateTime getPriseEnRevueLe()    { return priseEnRevueLe; }
    public UUID getPriseEnRevuePar()            { return priseEnRevuePar; }
    public LocalDateTime getDecideeLe()         { return decideeLe; }
    public UUID getDecideePar()                 { return decideePar; }
    public String getMotifRefus()               { return motifRefus; }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : un dossier enregistré reste lisible même si une
     * règle change plus tard.
     */
    public static final class Builder {
        private UUID prestataireId;
        private StatutCertification statut;
        private LocalDateTime demandeeLe;
        private LocalDateTime priseEnRevueLe;
        private UUID priseEnRevuePar;
        private LocalDateTime decideeLe;
        private UUID decideePar;
        private String motifRefus;

        private Builder() {
        }

        public Builder prestataireId(UUID prestataireId)          { this.prestataireId = prestataireId; return this; }
        public Builder statut(StatutCertification statut)         { this.statut = statut; return this; }
        public Builder demandeeLe(LocalDateTime demandeeLe)       { this.demandeeLe = demandeeLe; return this; }
        public Builder priseEnRevueLe(LocalDateTime priseLe)      { this.priseEnRevueLe = priseLe; return this; }
        public Builder priseEnRevuePar(UUID prisePar)             { this.priseEnRevuePar = prisePar; return this; }
        public Builder decideeLe(LocalDateTime decideeLe)         { this.decideeLe = decideeLe; return this; }
        public Builder decideePar(UUID decideePar)                { this.decideePar = decideePar; return this; }
        public Builder motifRefus(String motifRefus)              { this.motifRefus = motifRefus; return this; }

        public Certification build() {
            return new Certification(this);
        }
    }
}

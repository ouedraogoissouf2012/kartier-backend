package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.DevisInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Chiffrage d'une demande par son prestataire (#49). Le montant d'un devis {@link StatutDevis#ACCEPTE} est figé :
 * c'est la seule source du montant à payer (#4), jamais une valeur fournie par le payeur.
 *
 * <p>Règles portées ici :
 * <ul>
 *   <li>seul le prestataire de la demande propose ; seul son client accepte ou refuse ({@link Demande#participant}) ;
 *       un étranger à la demande reçoit le même refus que si la ressource n'existait pas ;</li>
 *   <li>une demande {@code TERMINEE} ou {@code ANNULEE} ne reçoit plus de devis et n'en fait plus accepter ;</li>
 *   <li>un devis ne quitte {@code PROPOSE} qu'une fois : un devis accepté n'est plus modifiable ;</li>
 *   <li>un devis n'est acceptable que pendant {@link #DUREE_VALIDITE} ; il reste refusable après.</li>
 * </ul>
 * Instances immuables : chaque transition renvoie un nouveau devis.
 */
public final class Devis {

    /** Franc CFA (XOF) : pas de subdivision, un montant est un entier strictement positif. */
    public static final long MONTANT_MIN_XOF = 1L;

    /**
     * Borne de vraisemblance (environ 15 000 €), contre les fautes de frappe et les montants absurdes. Ce n'est pas
     * le plafond d'un moyen de paiement : celui-ci sera appliqué par #4.
     */
    public static final long MONTANT_MAX_XOF = 10_000_000L;

    /** Même longueur que la description d'une demande (V4). */
    public static final int DESCRIPTION_LONGUEUR_MAX = 1000;

    /** Au-delà, le prix proposé n'engage plus le prestataire : le client doit en demander un nouveau. */
    public static final Duration DUREE_VALIDITE = Duration.ofDays(30);

    private static final DateTimeFormatter FORMAT_ECHEANCE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRENCH);

    private final UUID id;
    private final UUID demandeId;
    private final UUID prestataireId;
    private final long montantXof;
    private final String description;
    private final StatutDevis statut;
    private final LocalDateTime proposeLe;
    private final LocalDateTime expireLe;
    private final LocalDateTime clotureLe;

    private Devis(Builder b) {
        this.id = b.id;
        this.demandeId = b.demandeId;
        this.prestataireId = b.prestataireId;
        this.montantXof = b.montantXof;
        this.description = b.description;
        this.statut = b.statut;
        this.proposeLe = b.proposeLe;
        this.expireLe = b.expireLe;
        this.clotureLe = b.clotureLe;
    }

    /**
     * Nouveau devis {@code PROPOSE} sur {@code demande}, émis par {@code auteurId}, sans identifiant (attribué à
     * l'enregistrement). Contrôles dans cet ordre : accès, état de la demande, saisie.
     *
     * @throws AccesDevisRefuseException si l'auteur ne participe pas à la demande, ou n'en est pas le prestataire
     * @throws ConflitDevisException     si la demande est terminée ou annulée
     * @throws DevisInvalideException    si le montant ou la description sont invalides
     */
    public static Devis proposer(Demande demande, UUID auteurId, long montantXof, String description, LocalDateTime maintenant) {
        ParticipantDemande auteur = demande.participant(auteurId)
            .orElseThrow(AccesDevisRefuseException::demandeInaccessible);
        if (auteur != ParticipantDemande.PRESTATAIRE) {
            throw AccesDevisRefuseException.reserveAuPrestataire();
        }
        exigerDemandeOuverteAuxDevis(demande);
        exigerMontantValide(montantXof);
        String descriptionNette = descriptionValide(description);

        LocalDateTime horodatage = horodatage(maintenant);
        return builder()
            .demandeId(demande.getId())
            .prestataireId(auteurId)
            .montantXof(montantXof)
            .description(descriptionNette)
            .statut(StatutDevis.PROPOSE)
            .proposeLe(horodatage)
            .expireLe(horodatage.plus(DUREE_VALIDITE))
            .build();
    }

    /**
     * Acceptation par le client de la demande : le montant est figé.
     *
     * @throws AccesDevisRefuseException si l'utilisateur ne participe pas à la demande, ou n'en est pas le client
     * @throws ConflitDevisException     si le devis n'est plus en attente, si la demande est terminée ou annulée,
     *                                   ou si le devis a expiré
     */
    public Devis accepter(Demande demande, UUID userId, LocalDateTime maintenant) {
        exigerLeClient(demande, userId);
        exigerEnAttente("accepté");
        exigerDemandeOuverteAuxDevis(demande);
        LocalDateTime horodatage = horodatage(maintenant);
        if (estExpire(horodatage)) {
            throw new ConflitDevisException("Ce devis a expiré le " + FORMAT_ECHEANCE.format(expireLe)
                + " : demandez-en un nouveau au prestataire");
        }
        return clore(StatutDevis.ACCEPTE, horodatage);
    }

    /**
     * Refus par le client de la demande. Possible même après expiration ou clôture de la demande : clore un devis
     * en attente n'engage personne.
     *
     * @throws AccesDevisRefuseException si l'utilisateur ne participe pas à la demande, ou n'en est pas le client
     * @throws ConflitDevisException     si le devis n'est plus en attente
     */
    public Devis refuser(Demande demande, UUID userId, LocalDateTime maintenant) {
        exigerLeClient(demande, userId);
        exigerEnAttente("refusé");
        return clore(StatutDevis.REFUSE, horodatage(maintenant));
    }

    /**
     * Remplacement par une nouvelle proposition du prestataire (l'appelant a vérifié que c'est bien lui).
     *
     * @throws ConflitDevisException si le devis n'est plus en attente, en particulier s'il a été accepté
     */
    public Devis remplacer(LocalDateTime maintenant) {
        if (statut == StatutDevis.ACCEPTE) {
            throw new ConflitDevisException(
                "Un devis a déjà été accepté pour cette demande : il n'est plus modifiable");
        }
        exigerEnAttente("remplacé");
        return clore(StatutDevis.REMPLACE, horodatage(maintenant));
    }

    /** Vrai si le devis est encore en attente et que son échéance est atteinte. Un devis clos n'expire plus. */
    public boolean estExpire(LocalDateTime maintenant) {
        return statut == StatutDevis.PROPOSE && !maintenant.isBefore(expireLe);
    }

    /** Montant lisible dans un message : « 25 000 FCFA » (espace simple, indépendant de la locale du serveur). */
    public String libelleMontant() {
        return String.format(Locale.ROOT, "%,d", montantXof).replace(',', ' ') + " FCFA";
    }

    private void exigerLeClient(Demande demande, UUID userId) {
        if (!Objects.equals(demande.getId(), demandeId)) {
            throw new IllegalArgumentException("La demande " + demande.getId() + " n'est pas celle du devis " + id);
        }
        ParticipantDemande participant = demande.participant(userId)
            .orElseThrow(AccesDevisRefuseException::devisInaccessible);
        if (participant != ParticipantDemande.CLIENT) {
            throw AccesDevisRefuseException.reserveAuClient();
        }
    }

    private void exigerEnAttente(String participePasse) {
        if (statut != StatutDevis.PROPOSE) {
            throw new ConflitDevisException(
                "Ce devis est " + statut + " : il ne peut plus être " + participePasse);
        }
    }

    private Devis clore(StatutDevis cloture, LocalDateTime horodatage) {
        return toBuilder().statut(cloture).clotureLe(horodatage).build();
    }

    /**
     * Une demande reçoit des devis tant qu'elle n'est pas close. Un artisan chiffre souvent après être passé :
     * {@code EN_COURS} est donc admis. Le {@code switch} exhaustif oblige à trancher pour tout nouveau statut.
     */
    private static void exigerDemandeOuverteAuxDevis(Demande demande) {
        boolean ouverte = switch (demande.getStatut()) {
            case OUVERTE, EN_COURS -> true;
            case TERMINEE, ANNULEE -> false;
        };
        if (!ouverte) {
            throw new ConflitDevisException("La demande est " + demande.getStatut() + " : elle n'accepte plus de devis");
        }
    }

    private static void exigerMontantValide(long montantXof) {
        if (montantXof < MONTANT_MIN_XOF || montantXof > MONTANT_MAX_XOF) {
            throw new DevisInvalideException("Le montant d'un devis doit être compris entre "
                + MONTANT_MIN_XOF + " et " + MONTANT_MAX_XOF + " FCFA");
        }
    }

    private static String descriptionValide(String description) {
        String nette = description == null ? "" : description.strip();
        if (nette.isEmpty()) {
            throw new DevisInvalideException("La description du devis est obligatoire");
        }
        if (nette.chars().anyMatch(Devis::estUnCaractereDeControleInterdit)) {
            throw new DevisInvalideException("La description du devis contient un caractère de contrôle non autorisé");
        }
        if (nette.length() > DESCRIPTION_LONGUEUR_MAX) {
            throw new DevisInvalideException(
                "La description du devis dépasse " + DESCRIPTION_LONGUEUR_MAX + " caractères (" + nette.length() + ")");
        }
        return nette;
    }

    /**
     * Caractères de contrôle refusés, sauf la mise en forme d'un texte (saut de ligne, retour chariot, tabulation) :
     * ils n'ont rien à faire dans un devis, et PostgreSQL refuse l'octet nul (l'erreur finirait en 500).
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

    /** Builder pré-rempli avec une copie de tous les champs ({@code DevisTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .demandeId(demandeId)
            .prestataireId(prestataireId)
            .montantXof(montantXof)
            .description(description)
            .statut(statut)
            .proposeLe(proposeLe)
            .expireLe(expireLe)
            .clotureLe(clotureLe);
    }

    public UUID getId()                 { return id; }
    public UUID getDemandeId()          { return demandeId; }
    public UUID getPrestataireId()      { return prestataireId; }
    public long getMontantXof()         { return montantXof; }
    public String getDescription()      { return description; }
    public StatutDevis getStatut()      { return statut; }
    public LocalDateTime getProposeLe() { return proposeLe; }
    public LocalDateTime getExpireLe()  { return expireLe; }
    public LocalDateTime getClotureLe() { return clotureLe; }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : un devis enregistré reste lisible même si une
     * règle change plus tard (par exemple une borne de montant abaissée).
     */
    public static final class Builder {
        private UUID id;
        private UUID demandeId;
        private UUID prestataireId;
        private long montantXof;
        private String description;
        private StatutDevis statut;
        private LocalDateTime proposeLe;
        private LocalDateTime expireLe;
        private LocalDateTime clotureLe;

        private Builder() {
        }

        public Builder id(UUID id)                     { this.id = id; return this; }
        public Builder demandeId(UUID demandeId)       { this.demandeId = demandeId; return this; }
        public Builder prestataireId(UUID id)          { this.prestataireId = id; return this; }
        public Builder montantXof(long montantXof)     { this.montantXof = montantXof; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Builder statut(StatutDevis statut)      { this.statut = statut; return this; }
        public Builder proposeLe(LocalDateTime t)      { this.proposeLe = t; return this; }
        public Builder expireLe(LocalDateTime t)       { this.expireLe = t; return this; }
        public Builder clotureLe(LocalDateTime t)      { this.clotureLe = t; return this; }

        public Devis build() {
            return new Devis(this);
        }
    }
}

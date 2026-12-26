package com.kartier.domain.model.sequestre;

import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.FrancsCfa;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.litige.SituationLitigieuse;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Séquestre des fonds d'une demande (#5) : Kartier détient le paiement du client jusqu'à la fin de la prestation, puis
 * le libère au prestataire, le rembourse au client, ou le répartit selon la décision d'un litige (#9).
 *
 * <p>Règles portées ici (décisions et raisons : ADR 0005) :
 * <ul>
 *   <li><b>montant</b> : celui du devis accepté (#49), figé à l'ouverture ; jamais une valeur fournie par le payeur ;</li>
 *   <li><b>encaissement</b> : seul le prestataire de paiement (#4) le confirme, au montant exact du devis ; tant qu'il
 *       ne l'a pas fait, le séquestre est {@link StatutSequestre#PENDING} et rien ne prétend qu'un fonds existe ;</li>
 *   <li><b>litiges</b> ({@link SituationLitigieuse}) : un litige en cours bloque tout mouvement ; un litige tranché
 *       impose sa répartition ({@link DecisionLitige#repartir}), jamais la libération ordinaire ;</li>
 *   <li><b>libération</b> : par le client, une fois la prestation terminée ; sinon automatiquement à la fin du délai de
 *       signalement ({@link Litige#DELAI_DE_SIGNALEMENT}), jamais avant, sinon un litige ouvert ensuite n'aurait plus
 *       rien à bloquer ;</li>
 *   <li><b>remboursement</b> : intégral si la demande est annulée ;</li>
 *   <li>un séquestre réglé est définitif ; son ordre de règlement ({@link #ordreDeReglement()}) est ensuite transmis au
 *       prestataire de paiement ({@link StatutReglement}).</li>
 * </ul>
 * Contrôles dans cet ordre : accès (403, sans rien révéler à un tiers), état (409).
 *
 * <p>Toute décision dépend d'un instant {@code maintenant} fourni par l'appelant (l'horloge de l'application) ; les
 * dates enregistrées sont tronquées à la microseconde, précision de PostgreSQL. L'appelant verrouille la demande avant
 * toute transition : l'ouverture d'un litige prend le même verrou (ADR 0002). Instances immuables.
 */
public final class Sequestre {

    /** Longueur maximale d'une référence du prestataire de paiement (colonnes {@code VARCHAR(100)} de V23). */
    public static final int REFERENCE_LONGUEUR_MAX = 100;

    private final UUID id;
    private final UUID demandeId;
    private final UUID devisId;
    private final UUID clientId;
    private final UUID prestataireId;
    private final long montantXof;
    private final StatutSequestre statut;
    private final LocalDateTime creeLe;
    private final String referenceEncaissement;
    private final LocalDateTime encaisseLe;
    private final MotifCloture motifCloture;
    private final LocalDateTime closLe;
    private final Repartition repartition;
    private final UUID litigeId;
    private final StatutReglement reglement;
    private final String referenceReglement;
    private final LocalDateTime reglementTransmisLe;

    private Sequestre(Builder b) {
        this.id = b.id;
        this.demandeId = b.demandeId;
        this.devisId = b.devisId;
        this.clientId = b.clientId;
        this.prestataireId = b.prestataireId;
        this.montantXof = b.montantXof;
        this.statut = b.statut;
        this.creeLe = b.creeLe;
        this.referenceEncaissement = b.referenceEncaissement;
        this.encaisseLe = b.encaisseLe;
        this.motifCloture = b.motifCloture;
        this.closLe = b.closLe;
        this.repartition = b.repartition;
        this.litigeId = b.litigeId;
        this.reglement = b.reglement;
        this.referenceReglement = b.referenceReglement;
        this.reglementTransmisLe = b.reglementTransmisLe;
    }

    /**
     * Séquestre {@link StatutSequestre#PENDING} ouvert à l'acceptation de {@code devisAccepte}, sans identifiant
     * (attribué à l'enregistrement) : le paiement du montant du devis est attendu.
     *
     * @throws IllegalArgumentException si le devis n'est pas accepté, n'est pas celui de la demande ou n'a pas été émis
     *                                  par son prestataire
     */
    public static Sequestre ouvrir(Demande demande, Devis devisAccepte, LocalDateTime maintenant) {
        Objects.requireNonNull(demande, "demande");
        Objects.requireNonNull(devisAccepte, "devisAccepte");
        if (devisAccepte.getStatut() != StatutDevis.ACCEPTE) {
            throw new IllegalArgumentException("Seul un devis accepté ouvre un séquestre : devis " + devisAccepte.getId()
                + " " + devisAccepte.getStatut());
        }
        if (!Objects.equals(devisAccepte.getDemandeId(), demande.getId())) {
            throw new IllegalArgumentException("Le devis " + devisAccepte.getId() + " n'est pas celui de la demande " + demande.getId());
        }
        if (!Objects.equals(devisAccepte.getPrestataireId(), demande.getPrestataireId())) {
            throw new IllegalArgumentException("Le devis " + devisAccepte.getId() + " n'a pas été émis par le prestataire de la demande "
                + demande.getId());
        }
        return builder()
            .demandeId(demande.getId())
            .devisId(devisAccepte.getId())
            .clientId(demande.getClientId())
            .prestataireId(devisAccepte.getPrestataireId())
            .montantXof(devisAccepte.getMontantXof())
            .statut(StatutSequestre.PENDING)
            .creeLe(horodatage(maintenant))
            .build();
    }

    /**
     * Encaissement confirmé par le prestataire de paiement (#4) : les fonds sont détenus ({@link StatutSequestre#HELD}).
     * Après une annulation de la demande, le paiement est enregistré et aussitôt à rembourser en entier.
     *
     * @param reference      référence du paiement chez le prestataire de paiement
     * @param montantRecuXof montant effectivement reçu
     * @return vide si cette même confirmation a déjà été enregistrée (notification rejouée) : rien ne change
     * @throws ConflitSequestreException si le montant n'est pas celui du devis, ou si un autre paiement est déjà
     *                                   enregistré : rien n'est enregistré, le prestataire de paiement doit le traiter
     * @throws IllegalArgumentException  si la référence est absente, trop longue ou contient un caractère de contrôle
     */
    public Optional<Sequestre> encaisser(String reference, long montantRecuXof, LocalDateTime maintenant) {
        String referenceValide = referenceValide(reference, "d'encaissement");
        LocalDateTime horodatage = horodatage(maintenant);
        if (referenceValide.equals(referenceEncaissement)) {
            return Optional.empty();
        }
        return Optional.of(switch (statut) {
            case PENDING -> {
                exigerLeMontantDuDevis(montantRecuXof);
                yield vers(StatutSequestre.HELD).referenceEncaissement(referenceValide).encaisseLe(horodatage).build();
            }
            case CANCELLED -> {
                exigerLeMontantDuDevis(montantRecuXof);
                yield toBuilder().referenceEncaissement(referenceValide).encaisseLe(horodatage).build()
                    .regler(new Repartition(0, montantXof), MotifCloture.DEMANDE_ANNULEE, null, horodatage);
            }
            case HELD, RELEASED, REFUNDED, SPLIT -> throw new ConflitSequestreException(Motif.ENCAISSEMENT_EN_DOUBLE,
                "Un autre paiement est déjà enregistré pour ce séquestre (" + statut.libelle()
                    + ") : ce second paiement n'est pas enregistré");
        });
    }

    /**
     * Ce que la tâche planifiée doit faire de ce séquestre, selon sa demande et ses litiges (contrat de l'ADR 0002) :
     * <ul>
     *   <li>en attente de paiement : annulé si la demande l'est, sinon rien ;</li>
     *   <li>fonds détenus et litige en cours : rien ;</li>
     *   <li>fonds détenus et litige tranché : répartition de la décision, quel que soit l'état de la demande ;</li>
     *   <li>fonds détenus sans litige : remboursement si la demande est annulée ; libération si elle est terminée et que
     *       le délai de signalement est écoulé ; rien sinon.</li>
     * </ul>
     *
     * @param situation calculée sous le verrou de la demande, par {@link SituationLitigieuse#de}
     * @return le séquestre après régularisation ; vide s'il n'y a rien à faire (aucune écriture)
     * @throws IllegalArgumentException si la demande ou la situation ne sont pas celles du séquestre
     */
    public Optional<Sequestre> regulariser(Demande demande, SituationLitigieuse situation, LocalDateTime maintenant) {
        exigerSaDemande(demande, situation);
        Objects.requireNonNull(maintenant, "maintenant");
        return switch (statut) {
            case PENDING -> switch (demande.getStatut()) {
                case ANNULEE -> Optional.of(vers(StatutSequestre.CANCELLED)
                    .motifCloture(MotifCloture.DEMANDE_ANNULEE)
                    .closLe(horodatage(maintenant))
                    .build());
                case OUVERTE, EN_COURS, TERMINEE -> Optional.empty();
            };
            case HELD -> regulariserLesFondsDetenus(demande, situation, maintenant);
            case CANCELLED, RELEASED, REFUNDED, SPLIT -> Optional.empty();
        };
    }

    private Optional<Sequestre> regulariserLesFondsDetenus(Demande demande, SituationLitigieuse situation,
                                                            LocalDateTime maintenant) {
        return switch (situation.etat()) {
            case BLOQUE -> Optional.empty();
            case DECISION_A_APPLIQUER -> {
                Litige tranche = situation.litige().orElseThrow();
                DecisionLitige decision = situation.decision().orElseThrow();
                yield Optional.of(regler(decision.repartir(montantXof), MotifCloture.DECISION_LITIGE, tranche.getId(), maintenant));
            }
            case LIBRE -> switch (demande.getStatut()) {
                case ANNULEE -> Optional.of(regler(new Repartition(0, montantXof), MotifCloture.DEMANDE_ANNULEE, null, maintenant));
                case TERMINEE -> maintenant.isBefore(Litige.finDuDelaiDeSignalement(demande).orElseThrow())
                    ? Optional.empty()
                    : Optional.of(regler(new Repartition(montantXof, 0), MotifCloture.LIBERATION_AUTOMATIQUE, null, maintenant));
                case OUVERTE, EN_COURS -> Optional.empty();
            };
        };
    }

    /**
     * Le client confirme la prestation terminée : les fonds sont libérés au prestataire sans attendre la fin du délai de
     * signalement. C'est son choix de payeur : un litige ouvert ensuite ne pourra plus déplacer ces fonds (ADR 0005).
     *
     * @param situation calculée sous le verrou de la demande, par {@link SituationLitigieuse#de}
     * @throws AccesSequestreRefuseException si l'utilisateur ne participe pas à la demande, ou n'en est pas le client
     * @throws ConflitSequestreException     si aucun paiement n'a été reçu, si les fonds sont déjà réglés, si la
     *                                       prestation n'est pas terminée, ou si un litige est en cours ou tranché
     */
    public Sequestre libererSurConfirmation(Demande demande, UUID userId, SituationLitigieuse situation,
                                            LocalDateTime maintenant) {
        exigerSaDemande(demande, situation);
        if (exigerParticipant(demande, userId) != ParticipantDemande.CLIENT) {
            throw AccesSequestreRefuseException.reserveAuClient();
        }
        switch (statut) {
            case HELD -> { }
            case PENDING -> throw new ConflitSequestreException(Motif.PAIEMENT_NON_RECU,
                "Aucun paiement n'a encore été reçu pour cette demande : il n'y a rien à libérer");
            case CANCELLED -> throw new ConflitSequestreException(Motif.PAIEMENT_NON_RECU,
                "La demande a été annulée avant tout paiement : il n'y a rien à libérer");
            case RELEASED, REFUNDED, SPLIT -> throw new ConflitSequestreException(Motif.DEJA_REGLE,
                "Les fonds de cette demande ont déjà été réglés (" + statut.libelle() + ") : c'est définitif");
        }
        switch (demande.getStatut()) {
            case TERMINEE -> { }
            case OUVERTE, EN_COURS, ANNULEE -> throw new ConflitSequestreException(Motif.PRESTATION_NON_TERMINEE,
                "La prestation n'est pas terminée (demande " + demande.getStatut().libelle()
                    + ") : les fonds restent bloqués jusqu'à ce que le prestataire la termine");
        }
        switch (situation.etat()) {
            case LIBRE -> { }
            case BLOQUE -> throw new ConflitSequestreException(Motif.LITIGE_EN_COURS,
                "Un litige est en cours sur cette demande : les fonds restent bloqués jusqu'à sa résolution");
            case DECISION_A_APPLIQUER -> throw new ConflitSequestreException(Motif.DECISION_A_APPLIQUER,
                "Un litige a été tranché sur cette demande : les fonds suivent sa décision");
        }
        return regler(new Repartition(montantXof, 0), MotifCloture.CONFIRMATION_CLIENT, null, maintenant);
    }

    /**
     * Le prestataire de paiement a accepté l'ordre de règlement, sous sa référence. Ne dit pas que l'argent est arrivé.
     *
     * @throws IllegalStateException    si aucun ordre n'attend d'être transmis
     * @throws IllegalArgumentException si la référence est absente, trop longue ou contient un caractère de contrôle
     */
    public Sequestre reglementTransmis(String reference, LocalDateTime maintenant) {
        if (reglement != StatutReglement.A_TRANSMETTRE) {
            throw new IllegalStateException("Aucun ordre de règlement à transmettre pour le séquestre " + id + " (" + statut
                + ", règlement " + reglement + ")");
        }
        return toBuilder()
            .reglement(StatutReglement.TRANSMIS)
            .referenceReglement(referenceValide(reference, "de règlement"))
            .reglementTransmisLe(horodatage(maintenant))
            .build();
    }

    /**
     * L'ordre de règlement d'un séquestre réglé, à transmettre au prestataire de paiement.
     *
     * @throws IllegalStateException si les fonds ne sont pas réglés
     */
    public OrdreReglement ordreDeReglement() {
        if (!statut.estRegle()) {
            throw new IllegalStateException("Le séquestre " + id + " n'est pas réglé (" + statut + ") : aucun ordre de règlement");
        }
        return new OrdreReglement(id, demandeId, prestataireId, repartition.partPrestataireXof(), clientId,
            repartition.partClientXof(), referenceEncaissement);
    }

    /**
     * Date à laquelle les fonds seront libérés automatiquement si rien ne change : fonds détenus, prestation terminée,
     * aucun litige. Vide sinon (paiement attendu, prestation en cours, litige en cours ou tranché, fonds réglés).
     */
    public Optional<LocalDateTime> liberationAutomatiqueLe(Demande demande, SituationLitigieuse situation) {
        exigerSaDemande(demande, situation);
        if (statut != StatutSequestre.HELD || situation.etat() != EtatFondsLitige.LIBRE
            || demande.getStatut() != StatutDemande.TERMINEE) {
            return Optional.empty();
        }
        return Litige.finDuDelaiDeSignalement(demande);
    }

    /**
     * Rôle de {@code userId} dans la demande.
     *
     * @throws AccesSequestreRefuseException s'il n'y participe pas : même refus qu'une demande inexistante
     */
    public static ParticipantDemande exigerParticipant(Demande demande, UUID userId) {
        return demande.participant(userId).orElseThrow(AccesSequestreRefuseException::demandeInaccessible);
    }

    /**
     * Clôture la plus récente d'une demande terminée dont les fonds sont libérables à {@code maintenant} : la fin du délai
     * de signalement est atteinte. Sert à présélectionner les séquestres à régulariser ; la décision reste celle de
     * {@link #regulariser}.
     */
    public static LocalDateTime clotureAuPlusTardPourLiberation(LocalDateTime maintenant) {
        return maintenant.minus(Litige.DELAI_DE_SIGNALEMENT);
    }

    /**
     * Fonds attribués selon {@code repartitionDesFonds}, dont la somme vaut le montant séquestré : le montant entier, ou
     * {@link DecisionLitige#repartir}, exacte par construction. La base le refuse aussi ({@code ck_transactions_repartition}).
     */
    private Sequestre regler(Repartition repartitionDesFonds, MotifCloture motif, UUID litigeApplique, LocalDateTime maintenant) {
        return vers(StatutSequestre.pour(repartitionDesFonds))
            .motifCloture(motif)
            .closLe(horodatage(maintenant))
            .repartition(repartitionDesFonds)
            .litigeId(litigeApplique)
            .reglement(StatutReglement.A_TRANSMETTRE)
            .build();
    }

    /** Builder pré-rempli au statut {@code cible}, si la machine d'états le permet ({@link StatutSequestre#suivantsPossibles()}). */
    private Builder vers(StatutSequestre cible) {
        if (!statut.suivantsPossibles().contains(cible)) {
            throw new IllegalStateException("Le séquestre " + id + " ne peut pas passer de " + statut + " à " + cible);
        }
        return toBuilder().statut(cible);
    }

    private void exigerLeMontantDuDevis(long montantRecuXof) {
        if (montantRecuXof != montantXof) {
            throw new ConflitSequestreException(Motif.MONTANT_NON_CONFORME, "Montant reçu (" + FrancsCfa.libelle(montantRecuXof)
                + ") différent du devis accepté (" + FrancsCfa.libelle(montantXof) + ") : paiement non enregistré");
        }
    }

    private void exigerSaDemande(Demande demande, SituationLitigieuse situation) {
        if (!Objects.equals(demande.getId(), demandeId)) {
            throw new IllegalArgumentException("La demande " + demande.getId() + " n'est pas celle du séquestre " + id);
        }
        if (!Objects.equals(situation.demandeId(), demandeId)) {
            throw new IllegalArgumentException("La situation de la demande " + situation.demandeId()
                + " n'est pas celle du séquestre " + id);
        }
    }

    private static String referenceValide(String reference, String nature) {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("Référence " + nature + " absente");
        }
        if (reference.length() > REFERENCE_LONGUEUR_MAX) {
            throw new IllegalArgumentException("Référence " + nature + " de plus de " + REFERENCE_LONGUEUR_MAX + " caractères");
        }
        if (reference.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Référence " + nature + " avec un caractère de contrôle");
        }
        return reference;
    }

    /** Précision de stockage commune à la JVM et à PostgreSQL : ce qui est renvoyé est ce qui sera relu. */
    private static LocalDateTime horodatage(LocalDateTime maintenant) {
        return Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builder pré-rempli avec une copie de tous les champs ({@code SequestreTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .demandeId(demandeId)
            .devisId(devisId)
            .clientId(clientId)
            .prestataireId(prestataireId)
            .montantXof(montantXof)
            .statut(statut)
            .creeLe(creeLe)
            .referenceEncaissement(referenceEncaissement)
            .encaisseLe(encaisseLe)
            .motifCloture(motifCloture)
            .closLe(closLe)
            .repartition(repartition)
            .litigeId(litigeId)
            .reglement(reglement)
            .referenceReglement(referenceReglement)
            .reglementTransmisLe(reglementTransmisLe);
    }

    public UUID getId()                            { return id; }
    public UUID getDemandeId()                     { return demandeId; }
    public UUID getDevisId()                       { return devisId; }
    public UUID getClientId()                      { return clientId; }
    public UUID getPrestataireId()                 { return prestataireId; }
    public long getMontantXof()                    { return montantXof; }
    public StatutSequestre getStatut()             { return statut; }
    public LocalDateTime getCreeLe()               { return creeLe; }
    public String getReferenceEncaissement()       { return referenceEncaissement; }
    public LocalDateTime getEncaisseLe()           { return encaisseLe; }
    public MotifCloture getMotifCloture()          { return motifCloture; }
    public LocalDateTime getClosLe()               { return closLe; }
    public Optional<Repartition> getRepartition()  { return Optional.ofNullable(repartition); }
    public UUID getLitigeId()                      { return litigeId; }
    public StatutReglement getReglement()          { return reglement; }
    public String getReferenceReglement()          { return referenceReglement; }
    public LocalDateTime getReglementTransmisLe()  { return reglementTransmisLe; }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : un séquestre enregistré reste lisible même si une règle
     * change plus tard. La cohérence d'un séquestre enregistré est garantie par les contraintes de V23.
     */
    public static final class Builder {
        private UUID id;
        private UUID demandeId;
        private UUID devisId;
        private UUID clientId;
        private UUID prestataireId;
        private long montantXof;
        private StatutSequestre statut;
        private LocalDateTime creeLe;
        private String referenceEncaissement;
        private LocalDateTime encaisseLe;
        private MotifCloture motifCloture;
        private LocalDateTime closLe;
        private Repartition repartition;
        private UUID litigeId;
        private StatutReglement reglement;
        private String referenceReglement;
        private LocalDateTime reglementTransmisLe;

        private Builder() {
        }

        public Builder id(UUID id)                               { this.id = id; return this; }
        public Builder demandeId(UUID demandeId)                 { this.demandeId = demandeId; return this; }
        public Builder devisId(UUID devisId)                     { this.devisId = devisId; return this; }
        public Builder clientId(UUID clientId)                   { this.clientId = clientId; return this; }
        public Builder prestataireId(UUID prestataireId)         { this.prestataireId = prestataireId; return this; }
        public Builder montantXof(long montantXof)               { this.montantXof = montantXof; return this; }
        public Builder statut(StatutSequestre statut)            { this.statut = statut; return this; }
        public Builder creeLe(LocalDateTime t)                   { this.creeLe = t; return this; }
        public Builder referenceEncaissement(String reference)   { this.referenceEncaissement = reference; return this; }
        public Builder encaisseLe(LocalDateTime t)               { this.encaisseLe = t; return this; }
        public Builder motifCloture(MotifCloture motif)          { this.motifCloture = motif; return this; }
        public Builder closLe(LocalDateTime t)                   { this.closLe = t; return this; }
        public Builder repartition(Repartition repartition)      { this.repartition = repartition; return this; }
        public Builder litigeId(UUID litigeId)                   { this.litigeId = litigeId; return this; }
        public Builder reglement(StatutReglement reglement)      { this.reglement = reglement; return this; }
        public Builder referenceReglement(String reference)      { this.referenceReglement = reference; return this; }
        public Builder reglementTransmisLe(LocalDateTime t)      { this.reglementTransmisLe = t; return this; }

        public Sequestre build() {
            return new Sequestre(this);
        }
    }
}

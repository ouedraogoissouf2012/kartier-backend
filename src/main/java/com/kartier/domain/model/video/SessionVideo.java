package com.kartier.domain.model.video;

import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.exception.ReponseSessionVideoInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Session de consultation vidéo entre les deux participants d'une demande (#40, ADR 0019) : le devis à distance.
 *
 * <p>Transitions :
 * <ul>
 *   <li>(rien) → PROPOSEE : {@link #proposer} par un participant de la demande ;</li>
 *   <li>PROPOSEE → EN_COURS : {@link #rejoindre} par <b>l'autre</b> participant, tant que la proposition n'a pas
 *       expiré ;</li>
 *   <li>PROPOSEE → REFUSEE : {@link #refuser} par l'autre participant ;</li>
 *   <li>PROPOSEE ou EN_COURS → TERMINEE : {@link #terminer} par l'un ou l'autre — raccrocher, ou retirer sa
 *       proposition.</li>
 * </ul>
 *
 * <p>L'appartenance est tranchée ici, et elle est le critère central de l'issue : un tiers reçoit le même refus
 * qu'un participant dont l'état ne permet pas l'action, donc l'API ne lui apprend rien. Le contrôle d'appartenance
 * précède celui de l'état, pour la même raison que dans {@code Demande#changerStatut} (#21).
 *
 * <p>Instances immuables : chaque transition renvoie une nouvelle session.
 */
public final class SessionVideo {

    /**
     * Délai au bout duquel une proposition sans réponse expire. Sans lui, un participant verrait « appel en cours »
     * des heures plus tard, et aucune autre session ne pourrait s'ouvrir sur la demande. L'expiration n'est pas un
     * état enregistré : elle se déduit des dates, donc aucune tâche planifiée n'est nécessaire (ADR 0019).
     */
    public static final Duration DELAI_DE_REPONSE = Duration.ofMinutes(2);

    private final UUID id;
    private final UUID demandeId;
    private final UUID initiateurId;
    private final UUID destinataireId;
    private final StatutSessionVideo statut;
    private final LocalDateTime proposeeLe;
    private final LocalDateTime rejointeLe;
    private final LocalDateTime closeLe;

    private SessionVideo(Builder b) {
        this.id = b.id;
        this.demandeId = b.demandeId;
        this.initiateurId = b.initiateurId;
        this.destinataireId = b.destinataireId;
        this.statut = b.statut;
        this.proposeeLe = b.proposeeLe;
        this.rejointeLe = b.rejointeLe;
        this.closeLe = b.closeLe;
    }

    /**
     * Nouvelle session proposée par {@code initiateurId} à {@code destinataireId}, les deux participants de la
     * demande. Elle n'a pas encore d'identifiant : c'est la persistance qui le lui attribue
     * ({@code SaveSessionVideoPort#ouvrir}), comme pour un litige ({@code SaveLitigePort#ajouter}).
     *
     * @throws IllegalArgumentException si les deux participants sont la même personne : une session n'a pas de sens
     *                                  avec soi-même, et une demande dont le client est aussi le prestataire
     *                                  n'ouvre donc pas de consultation
     */
    public static SessionVideo proposer(UUID demandeId, UUID initiateurId, UUID destinataireId,
                                        LocalDateTime maintenant) {
        Objects.requireNonNull(initiateurId, "initiateurId");
        Objects.requireNonNull(destinataireId, "destinataireId");
        if (initiateurId.equals(destinataireId)) {
            throw new IllegalArgumentException("Une consultation vidéo demande deux personnes différentes");
        }
        return builder()
            .demandeId(Objects.requireNonNull(demandeId, "demandeId"))
            .initiateurId(initiateurId)
            .destinataireId(destinataireId)
            .statut(StatutSessionVideo.PROPOSEE)
            .proposeeLe(horodatage(maintenant))
            .build();
    }

    /**
     * Point d'entrée unique de la réponse du destinataire : {@code EN_COURS} pour rejoindre, {@code REFUSEE} pour
     * décliner. Une seule porte d'entrée, donc un seul endroit où l'appartenance et l'état sont contrôlés (même
     * principe que {@code Certification#appliquerDecisionAdmin}, #38).
     *
     * <p>L'appartenance est vérifiée <b>avant</b> la cible : un tiers qui demanderait n'importe quoi reçoit le refus
     * d'accès, et n'apprend donc rien sur les réponses que cette session accepte.
     *
     * @throws AccesSessionVideoRefuseException      si l'appelant n'est pas le destinataire de la proposition
     * @throws ReponseSessionVideoInvalideException  si {@code cible} n'est ni EN_COURS ni REFUSEE
     * @throws ConflitSessionVideoException          si la session n'attend plus de réponse, ou si elle a expiré
     */
    public SessionVideo repondre(UUID participantId, StatutSessionVideo cible, LocalDateTime maintenant) {
        exigerLeDestinataire(participantId);
        if (cible != StatutSessionVideo.EN_COURS && cible != StatutSessionVideo.REFUSEE) {
            throw ReponseSessionVideoInvalideException.cibleAttendue();
        }
        return cible == StatutSessionVideo.EN_COURS
            ? rejoindre(participantId, maintenant)
            : refuser(participantId, maintenant);
    }

    /**
     * Le destinataire rejoint la session.
     *
     * @throws AccesSessionVideoRefuseException si l'appelant n'est pas le destinataire de la proposition
     * @throws ConflitSessionVideoException     si la session n'attend plus de réponse, ou si la proposition a expiré
     */
    public SessionVideo rejoindre(UUID participantId, LocalDateTime maintenant) {
        exigerLeDestinataire(participantId);
        exigerUneReponsePossible(maintenant);
        return toBuilder()
            .statut(StatutSessionVideo.EN_COURS)
            .rejointeLe(horodatage(maintenant))
            .build();
    }

    /**
     * Le destinataire décline la session.
     *
     * @throws AccesSessionVideoRefuseException si l'appelant n'est pas le destinataire de la proposition
     * @throws ConflitSessionVideoException     si la session n'attend plus de réponse, ou si la proposition a expiré
     */
    public SessionVideo refuser(UUID participantId, LocalDateTime maintenant) {
        exigerLeDestinataire(participantId);
        exigerUneReponsePossible(maintenant);
        return toBuilder()
            .statut(StatutSessionVideo.REFUSEE)
            .closeLe(horodatage(maintenant))
            .build();
    }

    /**
     * L'un des deux participants met fin à la session : raccrocher, ou retirer une proposition sans réponse.
     *
     * @throws AccesSessionVideoRefuseException si l'appelant ne participe pas à la session
     * @throws ConflitSessionVideoException     si la session est déjà close
     */
    public SessionVideo terminer(UUID participantId, LocalDateTime maintenant) {
        exigerUnParticipant(participantId);
        if (statut.estClos()) {
            throw ConflitSessionVideoException.transitionImpossible(statut, StatutSessionVideo.TERMINEE);
        }
        return toBuilder()
            .statut(StatutSessionVideo.TERMINEE)
            .closeLe(horodatage(maintenant))
            .build();
    }

    /**
     * L'autre participant, à qui le signal émis par {@code emetteurId} est destiné.
     *
     * @throws AccesSessionVideoRefuseException si l'émetteur ne participe pas à la session
     * @throws ConflitSessionVideoException     si la session est close ou si la proposition a expiré
     */
    public UUID destinataireDuSignal(UUID emetteurId, LocalDateTime maintenant) {
        exigerUnParticipant(emetteurId);
        if (!statut.laisseCirculerLesSignaux()) {
            throw ConflitSessionVideoException.sessionClose(statut);
        }
        if (expiree(maintenant)) {
            throw ConflitSessionVideoException.expiree(DELAI_DE_REPONSE);
        }
        return emetteurId.equals(initiateurId) ? destinataireId : initiateurId;
    }

    /** L'utilisateur est l'un des deux participants de cette session. */
    public boolean participe(UUID utilisateurId) {
        return initiateurId.equals(utilisateurId) || destinataireId.equals(utilisateurId);
    }

    /**
     * La proposition est restée sans réponse au-delà du délai. Faux pour toute session qui a déjà reçu une réponse :
     * une session en cours ne se périme pas, et une session close n'a plus rien à périmer.
     */
    public boolean expiree(LocalDateTime maintenant) {
        Objects.requireNonNull(maintenant, "maintenant");
        return statut.attendUneReponse() && proposeeLe.plus(DELAI_DE_REPONSE).isBefore(horodatage(maintenant));
    }

    /** La session est encore vivante : ni close, ni expirée. C'est elle qui occupe la demande. */
    public boolean ouverte(LocalDateTime maintenant) {
        return !statut.estClos() && !expiree(maintenant);
    }

    /** Durée de la conversation, du moment où elle a été rejointe à sa clôture ; vide tant que l'un des deux manque. */
    public Optional<Duration> duree() {
        if (rejointeLe == null || closeLe == null) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(rejointeLe, closeLe));
    }

    private void exigerUnParticipant(UUID utilisateurId) {
        if (utilisateurId == null || !participe(utilisateurId)) {
            throw AccesSessionVideoRefuseException.sessionInaccessible();
        }
    }

    private void exigerLeDestinataire(UUID utilisateurId) {
        // L'initiateur reçoit le même refus qu'un tiers : ce n'est pas à lui de répondre à sa propre proposition.
        if (!destinataireId.equals(utilisateurId)) {
            throw AccesSessionVideoRefuseException.reponseReserveeAuDestinataire();
        }
    }

    private void exigerUneReponsePossible(LocalDateTime maintenant) {
        if (!statut.attendUneReponse()) {
            throw ConflitSessionVideoException.transitionImpossible(statut, StatutSessionVideo.EN_COURS);
        }
        if (expiree(maintenant)) {
            throw ConflitSessionVideoException.expiree(DELAI_DE_REPONSE);
        }
    }

    /** Précision de stockage commune à la JVM et à PostgreSQL : ce qui est renvoyé est ce qui sera relu. */
    private static LocalDateTime horodatage(LocalDateTime maintenant) {
        return Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builder pré-rempli avec une copie de tous les champs ({@code SessionVideoTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .id(id)
            .demandeId(demandeId)
            .initiateurId(initiateurId)
            .destinataireId(destinataireId)
            .statut(statut)
            .proposeeLe(proposeeLe)
            .rejointeLe(rejointeLe)
            .closeLe(closeLe);
    }

    public UUID getId()                      { return id; }
    public UUID getDemandeId()               { return demandeId; }
    public UUID getInitiateurId()            { return initiateurId; }
    public UUID getDestinataireId()          { return destinataireId; }
    public StatutSessionVideo getStatut()    { return statut; }
    public LocalDateTime getProposeeLe()     { return proposeeLe; }
    public LocalDateTime getRejointeLe()     { return rejointeLe; }
    public LocalDateTime getCloseLe()        { return closeLe; }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : une session enregistrée reste lisible même si une
     * règle change plus tard.
     */
    public static final class Builder {
        private UUID id;
        private UUID demandeId;
        private UUID initiateurId;
        private UUID destinataireId;
        private StatutSessionVideo statut;
        private LocalDateTime proposeeLe;
        private LocalDateTime rejointeLe;
        private LocalDateTime closeLe;

        private Builder() {
        }

        public Builder id(UUID id)                              { this.id = id; return this; }
        public Builder demandeId(UUID demandeId)                { this.demandeId = demandeId; return this; }
        public Builder initiateurId(UUID initiateurId)          { this.initiateurId = initiateurId; return this; }
        public Builder destinataireId(UUID destinataireId)      { this.destinataireId = destinataireId; return this; }
        public Builder statut(StatutSessionVideo statut)        { this.statut = statut; return this; }
        public Builder proposeeLe(LocalDateTime proposeeLe)     { this.proposeeLe = proposeeLe; return this; }
        public Builder rejointeLe(LocalDateTime rejointeLe)     { this.rejointeLe = rejointeLe; return this; }
        public Builder closeLe(LocalDateTime closeLe)           { this.closeLe = closeLe; return this; }

        public SessionVideo build() {
            return new SessionVideo(this);
        }
    }
}

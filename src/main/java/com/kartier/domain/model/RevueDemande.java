package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.exception.EvaluationInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Revue en double aveugle d'une demande (#7) : client et prestataire se notent l'un l'autre, chacun sans voir la
 * note de l'autre avant sa révélation.
 *
 * <p>Règles (#7, #25) :
 * <ul>
 *   <li>seule une demande {@link StatutDemande#TERMINEE} s'évalue, par l'un de ses deux participants, qui note
 *       l'autre ; l'évalué n'est jamais choisi par l'appelant ;</li>
 *   <li>une note par participant ;</li>
 *   <li>délai : {@link #DELAI_REVELATION} à compter de la clôture de la demande, c'est-à-dire de sa dernière mise à
 *       jour, fiable puisque TERMINEE est définitif. Le point de départ est le même pour les deux parties et ne
 *       dépend pas de la première note : personne ne repousse l'échéance de l'autre en notant tard ;</li>
 *   <li>révélation : à la seconde note, les deux notes sont révélées à cet instant ; sinon chaque note l'est à
 *       l'échéance ;</li>
 *   <li>plus aucune note n'est acceptée une fois l'échéance atteinte, ni une fois la note de l'autre partie visible :
 *       personne ne note en connaissant la note qu'il a reçue.</li>
 * </ul>
 *
 * <p>Toute décision dépend d'un instant {@code maintenant} fourni par l'appelant (l'horloge de l'application) :
 * aucune lecture de l'heure système ici.
 */
public final class RevueDemande {

    /** Délai entre la clôture de la demande et la révélation d'une note restée seule. */
    public static final Duration DELAI_REVELATION = Duration.ofHours(72);
    public static final int NOTE_MIN = 1;
    public static final int NOTE_MAX = 5;
    public static final int COMMENTAIRE_LONGUEUR_MAX = 500;

    private final Demande demande;
    private final List<Evaluation> evaluations;

    /**
     * @param demande     la demande évaluée
     * @param evaluations ses évaluations déjà enregistrées, au plus une par évaluateur
     * @throws IllegalArgumentException si une évaluation appartient à une autre demande, si un évaluateur a deux
     *                                  évaluations, ou si une demande terminée n'a pas de date de clôture
     */
    public RevueDemande(Demande demande, List<Evaluation> evaluations) {
        this.demande = Objects.requireNonNull(demande, "demande");
        this.evaluations = List.copyOf(Objects.requireNonNull(evaluations, "evaluations"));
        Set<UUID> evaluateurs = new HashSet<>();
        for (Evaluation evaluation : this.evaluations) {
            if (!demande.getId().equals(evaluation.getDemandeId())) {
                throw new IllegalArgumentException("Évaluation " + evaluation.getId() + " d'une autre demande que " + demande.getId());
            }
            if (!evaluateurs.add(evaluation.getEvaluateurId())) {
                throw new IllegalArgumentException("Deux évaluations de " + evaluation.getEvaluateurId() + " sur la demande " + demande.getId());
            }
        }
        if (demande.getStatut() == StatutDemande.TERMINEE && demande.getUpdatedAt() == null) {
            throw new IllegalArgumentException("Demande terminée " + demande.getId() + " sans date de clôture");
        }
    }

    /** Fin du délai d'évaluation : clôture de la demande + 72 h ; vide si la demande n'est pas terminée. */
    public Optional<LocalDateTime> echeance() {
        if (demande.getStatut() != StatutDemande.TERMINEE) {
            return Optional.empty();
        }
        return Optional.of(demande.getUpdatedAt().plus(DELAI_REVELATION));
    }

    /**
     * Note de {@code evaluateurId} sur l'autre participant, à l'instant {@code maintenant}.
     *
     * @throws AccesDemandeRefuseException  si l'évaluateur ne participe pas à la demande (avant tout autre contrôle,
     *                                      pour ne rien apprendre de la demande à un tiers)
     * @throws EvaluationInvalideException  si la note ou le commentaire sont invalides
     * @throws ConflitEvaluationException   si la demande ou sa revue ne permettent pas cette note
     */
    public SoumissionEvaluation soumettre(UUID evaluateurId, int note, String commentaire, LocalDateTime maintenant) {
        ParticipantDemande role = roleDe(evaluateurId);
        String texte = valider(note, commentaire);
        if (demande.getStatut() != StatutDemande.TERMINEE) {
            throw new ConflitEvaluationException(Motif.DEMANDE_NON_TERMINEE);
        }
        UUID evalue = autrePartie(role).orElseThrow(() -> new ConflitEvaluationException(Motif.AUCUNE_AUTRE_PARTIE));
        if (evaluationDe(evaluateurId).isPresent()) {
            throw new ConflitEvaluationException(Motif.DEJA_SOUMISE);
        }
        LocalDateTime echeance = echeance().orElseThrow();
        Optional<Evaluation> autre = evaluationDe(evalue);
        if (!maintenant.isBefore(echeance) || autre.filter(e -> e.estRevelee(maintenant)).isPresent()) {
            throw new ConflitEvaluationException(Motif.DELAI_DEPASSE);
        }

        Evaluation nouvelle = Evaluation.builder()
            .demandeId(demande.getId())
            .evaluateurId(evaluateurId)
            .evalueId(evalue)
            .note(note)
            .commentaire(texte)
            .createdAt(maintenant)
            .revealedAt(autre.isPresent() ? maintenant : echeance)
            .build();
        return new SoumissionEvaluation(nouvelle, autre.map(e -> e.toBuilder().revealedAt(maintenant).build()));
    }

    /**
     * Ce que {@code userId} peut voir de la revue à l'instant {@code maintenant} : sa note, et celle de l'autre
     * partie seulement si elle est révélée.
     *
     * @throws AccesDemandeRefuseException si l'utilisateur ne participe pas à la demande
     */
    public VueRevue vuePour(UUID userId, LocalDateTime maintenant) {
        ParticipantDemande role = roleDe(userId);
        Optional<LocalDateTime> echeance = echeance();
        Optional<UUID> autre = autrePartie(role);
        Evaluation donnee = evaluationDe(userId).orElse(null);
        Evaluation recue = autre.flatMap(this::evaluationDe).filter(e -> e.estRevelee(maintenant)).orElse(null);

        StatutRevue statut;
        if (echeance.isEmpty() || autre.isEmpty()) {
            statut = StatutRevue.NON_EVALUABLE;
        } else if (recue != null) {
            statut = StatutRevue.REVELEE;
        } else if (!maintenant.isBefore(echeance.get())) {
            statut = StatutRevue.CLOSE;
        } else if (donnee == null) {
            statut = StatutRevue.A_NOTER;
        } else {
            statut = StatutRevue.EN_ATTENTE;
        }
        return new VueRevue(demande.getId(), role, statut, echeance.orElse(null), donnee, recue);
    }

    private ParticipantDemande roleDe(UUID userId) {
        return demande.participant(userId)
            .orElseThrow(() -> new AccesDemandeRefuseException("Vous ne participez pas à cette demande"));
    }

    /** L'autre participant ; vide s'il n'existe plus, ou si le client est aussi le prestataire. */
    private Optional<UUID> autrePartie(ParticipantDemande role) {
        UUID moi = role == ParticipantDemande.CLIENT ? demande.getClientId() : demande.getPrestataireId();
        UUID autre = role == ParticipantDemande.CLIENT ? demande.getPrestataireId() : demande.getClientId();
        return Optional.ofNullable(autre).filter(id -> !id.equals(moi));
    }

    private Optional<Evaluation> evaluationDe(UUID evaluateurId) {
        return evaluations.stream().filter(e -> evaluateurId.equals(e.getEvaluateurId())).findFirst();
    }

    /** @return le commentaire sans espaces de bord, {@code null} s'il est vide */
    private static String valider(int note, String commentaire) {
        if (note < NOTE_MIN || note > NOTE_MAX) {
            throw new EvaluationInvalideException("La note doit être comprise entre " + NOTE_MIN + " et " + NOTE_MAX);
        }
        String texte = commentaire == null || commentaire.isBlank() ? null : commentaire.strip();
        if (texte != null && texte.length() > COMMENTAIRE_LONGUEUR_MAX) {
            throw new EvaluationInvalideException(
                "Le commentaire ne peut pas dépasser " + COMMENTAIRE_LONGUEUR_MAX + " caractères");
        }
        return texte;
    }
}

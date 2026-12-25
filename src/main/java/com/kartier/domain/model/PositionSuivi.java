package com.kartier.domain.model;

import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.vo.GeoLocation;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Dernière position connue du prestataire en chemin vers une demande (#11). Une position GPS est une donnée
 * personnelle sensible : n'en sont gardés que la demande, le point et l'instant de réception par le serveur, jamais
 * l'identité du prestataire (déduite de la demande), ni un trajet (une position remplace la précédente), ni une
 * précision ou un horodatage du téléphone.
 *
 * <p>Règles portées ici :
 * <ul>
 *   <li><b>publier</b> : seul le prestataire de la demande, et seulement pendant l'intervention ({@code EN_COURS}) ;
 *       contrôles dans l'ordre accès, rôle, état, coordonnées, pour qu'un tiers n'apprenne rien ;</li>
 *   <li><b>fréquence</b> : une position au plus toutes les {@link #INTERVALLE_MINIMAL} par demande ;</li>
 *   <li><b>suivre</b> (abonnement temps réel, lecture) : seul le client de la demande. Le prestataire connaît sa
 *       position ; le lui refuser empêche qu'un jeton de prestataire volé serve à le pister ;</li>
 *   <li><b>expiration</b> : {@link #DUREE_CONSERVATION} après la réception, selon l'horloge du serveur ; une position
 *       n'est plus visible dès son expiration, avant même d'être purgée, ni une fois l'intervention finie.</li>
 * </ul>
 */
public record PositionSuivi(UUID demandeId, GeoLocation coordonnees, LocalDateTime recueLe) {

    /** Au-delà, la position est effacée : elle n'aide plus à attendre le prestataire. */
    public static final Duration DUREE_CONSERVATION = Duration.ofHours(4);

    /**
     * Protège le client abonné (données mobiles, batterie) d'un téléphone qui publierait à chaque mesure GPS. Un
     * client recommandé publie toutes les 5 à 10 s : l'intervalle laisse une large marge à la gigue du réseau.
     */
    public static final Duration INTERVALLE_MINIMAL = Duration.ofSeconds(2);

    /** Reconstitution sans contrôle métier (persistance, tests) ; les coordonnées sont déjà valides par construction. */
    public PositionSuivi {
        Objects.requireNonNull(demandeId, "demandeId");
        Objects.requireNonNull(coordonnees, "coordonnees");
        Objects.requireNonNull(recueLe, "recueLe");
    }

    /**
     * Nouvelle position publiée par {@code auteurId} sur {@code demande}, datée de {@code maintenant} (horloge du
     * serveur, à la microseconde). La fréquence se contrôle ensuite par {@link #exigerIntervalleRespectePar}.
     *
     * @throws AccesSuiviRefuseException si l'auteur ne participe pas à la demande, ou n'en est pas le prestataire
     * @throws ConflitSuiviException     si la demande n'est pas {@code EN_COURS}
     * @throws com.kartier.domain.exception.CoordonneesInvalidesException si les coordonnées sont invalides
     */
    public static PositionSuivi publier(Demande demande, UUID auteurId, double latitude, double longitude,
                                        LocalDateTime maintenant) {
        ParticipantDemande auteur = demande.participant(auteurId)
            .orElseThrow(AccesSuiviRefuseException::demandeInaccessible);
        if (auteur != ParticipantDemande.PRESTATAIRE) {
            throw AccesSuiviRefuseException.publicationReserveeAuPrestataire();
        }
        if (!suiviActif(demande.getStatut())) {
            throw new ConflitSuiviException(demande.getStatut());
        }
        GeoLocation coordonnees = new GeoLocation(latitude, longitude);
        return new PositionSuivi(demande.getId(), coordonnees,
            Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS));
    }

    /**
     * Refuse {@code suivante} si elle arrive moins de {@link #INTERVALLE_MINIMAL} après cette position. Une position
     * précédente datée dans le futur (horloge du serveur recalée en arrière) ne bloque pas le suivi.
     *
     * @throws PublicationTropFrequenteException si l'intervalle n'est pas respecté
     */
    public void exigerIntervalleRespectePar(PositionSuivi suivante) {
        exigerMemeDemande(suivante.demandeId());
        LocalDateTime autoriseeDes = recueLe.plus(INTERVALLE_MINIMAL);
        if (!suivante.recueLe().isBefore(recueLe) && suivante.recueLe().isBefore(autoriseeDes)) {
            throw new PublicationTropFrequenteException(INTERVALLE_MINIMAL, Duration.between(suivante.recueLe(), autoriseeDes));
        }
    }

    /**
     * Seul le client de la demande suit la position de son prestataire, quel que soit le statut de la demande (rien
     * n'est publié hors intervention).
     *
     * @throws AccesSuiviRefuseException si l'utilisateur ne participe pas à la demande, ou n'en est pas le client
     */
    public static void exigerLeClient(Demande demande, UUID userId) {
        ParticipantDemande participant = demande.participant(userId)
            .orElseThrow(AccesSuiviRefuseException::demandeInaccessible);
        if (participant != ParticipantDemande.CLIENT) {
            throw AccesSuiviRefuseException.suiviReserveAuClient();
        }
    }

    /**
     * Le suivi n'existe que pendant l'intervention. Le {@code switch} exhaustif oblige à trancher pour tout nouveau
     * statut de demande.
     */
    public static boolean suiviActif(StatutDemande statut) {
        return switch (statut) {
            case EN_COURS -> true;
            case OUVERTE, TERMINEE, ANNULEE -> false;
        };
    }

    /** Les positions reçues à cet instant ou avant sont expirées à {@code maintenant}. */
    public static LocalDateTime limiteDeConservation(LocalDateTime maintenant) {
        return maintenant.minus(DUREE_CONSERVATION);
    }

    public LocalDateTime expireLe() {
        return recueLe.plus(DUREE_CONSERVATION);
    }

    /** Vrai à partir de {@link #expireLe()}, incluse. */
    public boolean estExpiree(LocalDateTime maintenant) {
        return !maintenant.isBefore(expireLe());
    }

    /** Ce que le client de {@code demande} peut encore voir : intervention en cours et position non expirée. */
    public boolean estVisible(Demande demande, LocalDateTime maintenant) {
        exigerMemeDemande(demande.getId());
        return suiviActif(demande.getStatut()) && !estExpiree(maintenant);
    }

    /** Sans les coordonnées : une position ne doit pas finir dans un journal par un simple {@code toString}. */
    @Override
    public String toString() {
        return "PositionSuivi[demandeId=" + demandeId + ", recueLe=" + recueLe + "]";
    }

    private void exigerMemeDemande(UUID autreDemande) {
        if (!demandeId.equals(autreDemande)) {
            throw new IllegalArgumentException("Position de la demande " + demandeId + " comparée à la demande " + autreDemande);
        }
    }
}

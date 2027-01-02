package com.kartier.application.fake;

import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.application.port.out.SaveSessionVideoPort;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des sessions de consultation vidéo (#40), substitut LSP de
 * {@code SessionVideoPersistenceAdapter}. Elle reproduit le contrat de l'adapter réel, vérifié sur PostgreSQL par
 * {@code SessionVideoPersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #ouvrir} refuse une session si la demande en a déjà une EN_COURS (index unique partiel de V30) ;
 *       l'unicité d'une session <em>vivante</em>, qui dépend de l'heure, revient au verrou posé sur la demande ;</li>
 *   <li>{@link #enregistrerTransition} n'écrit que si la session est encore au statut {@code statutAvant}, et lève
 *       {@link ConflitSessionVideoException} sinon ;</li>
 *   <li>{@link #findByDemandeId} rend le journal de la plus récente à la plus ancienne.</li>
 * </ul>
 */
public class InMemorySessionVideoStore implements LoadSessionVideoPort, SaveSessionVideoPort {

    private final Map<UUID, SessionVideo> sessions = new LinkedHashMap<>();
    private final List<SessionVideo> enregistrements = new ArrayList<>();
    private RuntimeException echecAuProchainEnregistrement;

    @Override
    public Optional<SessionVideo> findById(UUID sessionId) {
        return Optional.ofNullable(sessions.get(sessionId));
    }

    @Override
    public Optional<SessionVideo> findOuverteByDemandeId(UUID demandeId, LocalDateTime maintenant) {
        return sessions.values().stream()
            .filter(session -> session.getDemandeId().equals(demandeId))
            .filter(session -> session.ouverte(maintenant))
            .findFirst();
    }

    @Override
    public List<SessionVideo> findByDemandeId(UUID demandeId) {
        return sessions.values().stream()
            .filter(session -> session.getDemandeId().equals(demandeId))
            .sorted(Comparator.comparing(SessionVideo::getProposeeLe).reversed())
            .toList();
    }

    @Override
    public SessionVideo ouvrir(SessionVideo session) {
        echouerSiDemande();
        if (session.getId() != null) {
            throw new IllegalArgumentException("Une session à ouvrir n'a pas encore d'identifiant : " + session.getId());
        }
        // Ce que V30 garantit, et rien de plus : au plus une session EN_COURS par demande.
        boolean dejaEnCours = sessions.values().stream()
            .filter(existante -> existante.getDemandeId().equals(session.getDemandeId()))
            .anyMatch(existante -> existante.getStatut() == StatutSessionVideo.EN_COURS);
        if (dejaEnCours) {
            throw ConflitSessionVideoException.sessionDejaOuverte();
        }
        SessionVideo avecId = session.toBuilder().id(UUID.randomUUID()).build();
        sessions.put(avecId.getId(), avecId);
        enregistrements.add(avecId);
        return avecId;
    }

    @Override
    public SessionVideo enregistrerTransition(StatutSessionVideo statutAvant, SessionVideo apres) {
        echouerSiDemande();
        SessionVideo enBase = sessions.get(apres.getId());
        if (enBase == null || enBase.getStatut() != statutAvant) {
            // Écriture conditionnelle : la session a changé depuis sa lecture.
            throw ConflitSessionVideoException.sessionModifiee();
        }
        sessions.put(apres.getId(), apres);
        enregistrements.add(apres);
        return apres;
    }

    /** Ajoute une session existante sans passer par les écritures (arrange des tests). */
    public void existe(SessionVideo session) {
        sessions.put(session.getId(), session);
    }

    /** Fait échouer la prochaine écriture avec l'exception donnée (modification concurrente). */
    public void echouerAuProchainEnregistrement(RuntimeException echec) {
        this.echecAuProchainEnregistrement = echec;
    }

    /** Sessions écrites, dans l'ordre d'appel. */
    public List<SessionVideo> enregistrements() {
        return List.copyOf(enregistrements);
    }

    private void echouerSiDemande() {
        if (echecAuProchainEnregistrement != null) {
            RuntimeException echec = echecAuProchainEnregistrement;
            echecAuProchainEnregistrement = null;
            throw echec;
        }
    }
}

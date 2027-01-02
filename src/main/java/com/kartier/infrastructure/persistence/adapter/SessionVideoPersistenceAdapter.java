package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadSessionVideoPort;
import com.kartier.application.port.out.SaveSessionVideoPort;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.infrastructure.persistence.entity.SessionVideoEntity;
import com.kartier.infrastructure.persistence.repository.SessionVideoJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistance des sessions de consultation vidéo (#40, ADR 0019).
 *
 * <ul>
 *   <li>{@link #ouvrir} : l'index unique partiel {@code uq_sessions_video_en_cours} de V30 refuse une seconde session
 *       EN_COURS sur la même demande ; cette violation, et elle seule, devient une
 *       {@link ConflitSessionVideoException}. L'unicité d'une session <em>vivante</em>, qui dépend de l'heure
 *       courante, revient au verrou que le use case pose sur la demande ;</li>
 *   <li>{@link #enregistrerTransition} : mise à jour conditionnelle ({@code WHERE statut = statut lu}) ; si une autre
 *       requête a déjà fait changer la session d'état, rien n'est écrit et c'est un conflit ;</li>
 *   <li>{@link #findOuverteByDemandeId} : la base rend les sessions non closes, le domaine tranche l'expiration. La
 *       comparer à {@code NOW()} en base contredirait l'horloge de l'application, dont dépendent les transitions.</li>
 * </ul>
 * Les <b>écritures</b> exigent la transaction du use case ({@link Propagation#MANDATORY}) ; les lectures ne
 * l'imposent pas, comme partout ailleurs dans le dépôt, pour rester inspectables hors transaction.
 *
 * <p>Aucun contenu de signal n'est enregistré : une offre SDP et des candidats ICE portent les adresses IP des deux
 * appareils.
 */
@Component
@RequiredArgsConstructor
public class SessionVideoPersistenceAdapter implements LoadSessionVideoPort, SaveSessionVideoPort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private final SessionVideoJpaRepository repository;

    @Override
    public Optional<SessionVideo> findById(UUID sessionId) {
        return repository.findById(sessionId).map(SessionVideoPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<SessionVideo> findOuverteByDemandeId(UUID demandeId, LocalDateTime maintenant) {
        return repository.findNonCloses(demandeId).stream()
            .map(SessionVideoPersistenceAdapter::toDomain)
            .filter(session -> session.ouverte(maintenant))
            .findFirst();
    }

    @Override
    public List<SessionVideo> findByDemandeId(UUID demandeId) {
        return repository.findJournal(demandeId).stream()
            .map(SessionVideoPersistenceAdapter::toDomain)
            .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionVideo ouvrir(SessionVideo session) {
        if (session.getId() != null) {
            throw new IllegalArgumentException("Une session à ouvrir n'a pas encore d'identifiant : " + session.getId());
        }
        SessionVideo avecId = session.toBuilder().id(UUID.randomUUID()).build();
        try {
            // flush immédiat : la violation d'unicité éventuelle surgit ici, où elle peut être traduite.
            repository.saveAndFlush(toEntity(avecId));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw ConflitSessionVideoException.sessionDejaOuverte();
            }
            throw violation;
        }
        return avecId;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionVideo enregistrerTransition(StatutSessionVideo statutAvant, SessionVideo apres) {
        if (apres.getId() == null) {
            throw new IllegalArgumentException("Une transition porte sur une session enregistrée");
        }
        int lignes = repository.remplacerSiInchange(apres.getId(), statutAvant.name(), apres.getStatut().name(),
            apres.getRejointeLe(), apres.getCloseLe());
        if (lignes == 0) {
            throw ConflitSessionVideoException.sessionModifiee();
        }
        return apres;
    }

    private static boolean estUneViolationDUnicite(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && VIOLATION_D_UNICITE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static SessionVideoEntity toEntity(SessionVideo s) {
        return new SessionVideoEntity(s.getId(), s.getDemandeId(), s.getInitiateurId(), s.getDestinataireId(),
            s.getStatut().name(), s.getProposeeLe(), s.getRejointeLe(), s.getCloseLe());
    }

    private static SessionVideo toDomain(SessionVideoEntity e) {
        return SessionVideo.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .initiateurId(e.getInitiateurId())
            .destinataireId(e.getDestinataireId())
            .statut(StatutSessionVideo.valueOf(e.getStatut()))
            .proposeeLe(e.getProposeeLe())
            .rejointeLe(e.getRejointeLe())
            .closeLe(e.getCloseLe())
            .build();
    }
}

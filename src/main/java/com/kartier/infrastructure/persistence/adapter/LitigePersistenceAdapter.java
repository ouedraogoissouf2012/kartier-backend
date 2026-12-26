package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitLitigeException.Motif;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.LitigeEntity;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistance des litiges (#9). Les deux écritures laissent la base arbitrer les requêtes concurrentes :
 * <ul>
 *   <li>{@link #ajouter} : les index uniques de V19 refusent un second litige non retiré sur une demande, ou un second
 *       litige du même auteur ; ces violations, et elles seules, deviennent une {@link ConflitLitigeException} ;</li>
 *   <li>{@link #enregistrer} : mise à jour conditionnelle ({@code WHERE statut = statut lu}) ; si une autre requête a
 *       déjà fait passer le litige à une autre étape, rien n'est écrit et c'est un conflit.</li>
 * </ul>
 * Les écritures exigent la transaction du use case ({@link Propagation#MANDATORY}).
 */
@Component
@RequiredArgsConstructor
public class LitigePersistenceAdapter implements LoadLitigePort, SaveLitigePort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private final LitigeJpaRepository repository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Litige ajouter(Litige litige) {
        if (litige.getId() != null) {
            throw new IllegalArgumentException("Un litige à ajouter n'a pas encore d'identifiant : " + litige.getId());
        }
        try {
            // flush immédiat : la violation d'unicité éventuelle surgit ici, où elle peut être traduite.
            return toDomain(repository.saveAndFlush(toEntity(litige)));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw new ConflitLitigeException(Motif.MODIFICATION_CONCURRENTE,
                    "Un litige vient d'être ouvert sur cette demande : rechargez-la avant de recommencer");
            }
            throw violation;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Litige enregistrer(Litige avant, Litige apres) {
        if (avant.getId() == null || !avant.getId().equals(apres.getId())) {
            throw new IllegalArgumentException("Une transition porte sur un seul litige enregistré : " + avant.getId()
                + " → " + apres.getId());
        }
        Optional<DecisionLitige> decision = apres.getDecision();
        int modifies = repository.enregistrerSiStatut(
            apres.getId(), avant.getStatut(), apres.getStatut(),
            apres.getMediationLe(), apres.getMediationDemandeePar(),
            apres.getArbitrageLe(), apres.getArbitrageDemandePar(),
            apres.getClosLe(),
            decision.map(DecisionLitige::enFaveurDe).orElse(null),
            decision.map(d -> (short) d.partPrestatairePourcent()).orElse(null),
            decision.map(DecisionLitige::motivation).orElse(null),
            decision.map(DecisionLitige::decideePar).orElse(null));
        if (modifies == 0) {
            throw new ConflitLitigeException(Motif.MODIFICATION_CONCURRENTE,
                "Ce litige vient d'être modifié : rechargez-le avant de recommencer");
        }
        return apres;
    }

    @Override
    public Optional<Litige> findById(UUID id) {
        return repository.findById(id).map(LitigePersistenceAdapter::toDomain);
    }

    @Override
    public List<Litige> findByDemandeId(UUID demandeId) {
        return repository.findByDemandeIdOrderByOuvertLeDescIdDesc(demandeId).stream()
            .map(LitigePersistenceAdapter::toDomain)
            .toList();
    }

    @Override
    public Tranche<Litige> findByStatutIn(Set<StatutLitige> statuts, Pagination pagination) {
        List<LitigeEntity> lus = pagination.curseur()
            .map(apres -> repository.findFileApres(statuts, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findFile(statuts, Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.getOuvertLe(), lu.getId()),
            LitigePersistenceAdapter::toDomain);
    }

    private static boolean estUneViolationDUnicite(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && VIOLATION_D_UNICITE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static LitigeEntity toEntity(Litige l) {
        Optional<DecisionLitige> decision = l.getDecision();
        return LitigeEntity.builder()
            .demandeId(l.getDemandeId())
            .auteurId(l.getAuteurId())
            .roleAuteur(l.getRoleAuteur())
            .motif(l.getMotif())
            .description(l.getDescription())
            .statut(l.getStatut())
            .ouvertLe(l.getOuvertLe())
            .mediationLe(l.getMediationLe())
            .mediationDemandeePar(l.getMediationDemandeePar())
            .arbitrageLe(l.getArbitrageLe())
            .arbitrageDemandePar(l.getArbitrageDemandePar())
            .closLe(l.getClosLe())
            .enFaveurDe(decision.map(DecisionLitige::enFaveurDe).orElse(null))
            .partPrestatairePourcent(decision.map(d -> (short) d.partPrestatairePourcent()).orElse(null))
            .motivation(decision.map(DecisionLitige::motivation).orElse(null))
            .decidePar(decision.map(DecisionLitige::decideePar).orElse(null))
            .build();
    }

    private static Litige toDomain(LitigeEntity e) {
        DecisionLitige decision = e.getEnFaveurDe() == null ? null : new DecisionLitige(e.getEnFaveurDe(),
            e.getPartPrestatairePourcent(), e.getMotivation(), e.getDecidePar(), e.getClosLe());
        return Litige.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .auteurId(e.getAuteurId())
            .roleAuteur(e.getRoleAuteur())
            .motif(e.getMotif())
            .description(e.getDescription())
            .statut(e.getStatut())
            .ouvertLe(e.getOuvertLe())
            .mediationLe(e.getMediationLe())
            .mediationDemandeePar(e.getMediationDemandeePar())
            .arbitrageLe(e.getArbitrageLe())
            .arbitrageDemandePar(e.getArbitrageDemandePar())
            .closLe(e.getClosLe())
            .decision(decision)
            .build();
    }
}

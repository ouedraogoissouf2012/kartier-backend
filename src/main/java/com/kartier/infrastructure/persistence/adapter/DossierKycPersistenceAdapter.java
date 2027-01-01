package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.SaveDossierKycPort;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.DossierKycEntity;
import com.kartier.infrastructure.persistence.repository.DossierKycJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistance des dossiers KYC (#8). Les écritures laissent la base arbitrer les requêtes concurrentes :
 * <ul>
 *   <li>première soumission : insertion ; une autre première soumission déjà enregistrée viole la clé primaire, et
 *       cette violation d'unicité, elle seule, devient une {@link ConflitKycException} ;</li>
 *   <li>transition suivante : mise à jour conditionnelle sur le statut et la clé lus ; si une autre requête a déjà
 *       modifié le dossier, rien n'est écrit et c'est un conflit.</li>
 * </ul>
 * Les écritures exigent la transaction du use case ({@link Propagation#MANDATORY}) : le dossier et la pièce stockée
 * sont validés ou annulés ensemble.
 */
@Component
@RequiredArgsConstructor
public class DossierKycPersistenceAdapter implements LoadDossierKycPort, SaveDossierKycPort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private final DossierKycJpaRepository repository;

    @Override
    public Optional<DossierKyc> findByPrestataireId(UUID prestataireId) {
        return repository.findById(prestataireId).map(DossierKycPersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<DossierKyc> findByStatut(StatutKyc statut, Pagination pagination) {
        List<DossierKycEntity> lus = pagination.curseur()
            .map(apres -> repository.findFileApres(statut, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findFile(statut, Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.getSoumisLe(), lu.getPrestataireId()),
            DossierKycPersistenceAdapter::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public DossierKyc enregistrer(DossierKyc avant, DossierKyc apres) {
        if (!avant.getPrestataireId().equals(apres.getPrestataireId())) {
            throw new IllegalArgumentException("Une transition porte sur un seul dossier : " + avant.getPrestataireId()
                + " ≠ " + apres.getPrestataireId());
        }
        if (apres.getStatut() == StatutKyc.NOT_SUBMITTED) {
            throw new IllegalArgumentException("Un dossier NOT_SUBMITTED n'est jamais enregistré");
        }
        if (avant.getStatut() == StatutKyc.NOT_SUBMITTED) {
            return inserer(apres);
        }
        int modifies = repository.remplacerSiInchange(
            apres.getPrestataireId(), avant.getStatut(), avant.getCleDocument(),
            apres.getStatut(), apres.getCleDocument(), apres.getTypeDocument(),
            apres.getSoumisLe(), apres.getDecideLe(), apres.getDecidePar(), apres.getMotifRefus());
        if (modifies == 0) {
            throw ConflitKycException.dossierModifie();
        }
        return apres;
    }

    private DossierKyc inserer(DossierKyc dossier) {
        try {
            // flush immédiat : la violation de la clé primaire surgit ici, où elle peut être traduite.
            return toDomain(repository.saveAndFlush(toEntity(dossier)));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw ConflitKycException.soumissionConcurrente();
            }
            throw violation;
        }
    }

    private static boolean estUneViolationDUnicite(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && VIOLATION_D_UNICITE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static DossierKycEntity toEntity(DossierKyc d) {
        return DossierKycEntity.builder()
            .prestataireId(d.getPrestataireId())
            .statut(d.getStatut())
            .cleDocument(d.getCleDocument())
            .typeDocument(d.getTypeDocument())
            .soumisLe(d.getSoumisLe())
            .decideLe(d.getDecideLe())
            .decidePar(d.getDecidePar())
            .motifRefus(d.getMotifRefus())
            .nouveau(true)
            .build();
    }

    private static DossierKyc toDomain(DossierKycEntity e) {
        return DossierKyc.builder()
            .prestataireId(e.getPrestataireId())
            .statut(e.getStatut())
            .cleDocument(e.getCleDocument())
            .typeDocument(e.getTypeDocument())
            .soumisLe(e.getSoumisLe())
            .decideLe(e.getDecideLe())
            .decidePar(e.getDecidePar())
            .motifRefus(e.getMotifRefus())
            .build();
    }
}

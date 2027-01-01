package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadDevisPort;
import com.kartier.application.port.out.SaveDevisPort;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.DevisEntity;
import com.kartier.infrastructure.persistence.repository.DevisJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Persistance des devis (#49). Les deux écritures laissent la base arbitrer les requêtes concurrentes :
 * <ul>
 *   <li>{@link #ajouter} : l'index unique partiel {@code ux_devis_actif_par_demande} (V13) refuse un second devis
 *       actif sur une demande ; cette violation, et elle seule, devient une {@link ConflitDevisException} ;</li>
 *   <li>{@link #cloturer} : mise à jour conditionnelle ({@code WHERE statut = 'PROPOSE'}) ; si une autre requête a
 *       déjà clos le devis, rien n'est écrit et c'est un conflit.</li>
 * </ul>
 * Les écritures exigent la transaction du use case ({@link Propagation#MANDATORY}) : remplacer l'ancien devis et
 * ajouter le nouveau doivent être validés ou annulés ensemble.
 */
@Component
@RequiredArgsConstructor
public class DevisPersistenceAdapter implements LoadDevisPort, SaveDevisPort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private static final Set<StatutDevis> STATUTS_ACTIFS = Arrays.stream(StatutDevis.values())
        .filter(StatutDevis::estActif)
        .collect(Collectors.toUnmodifiableSet());

    private final DevisJpaRepository repository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Devis ajouter(Devis devis) {
        if (devis.getId() != null) {
            throw new IllegalArgumentException("Un devis à ajouter n'a pas encore d'identifiant : " + devis.getId());
        }
        try {
            // flush immédiat : la violation d'unicité éventuelle surgit ici, où elle peut être traduite.
            return toDomain(repository.saveAndFlush(toEntity(devis)));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw ConflitDevisException.autreDevisPropose();
            }
            throw violation;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Devis cloturer(Devis devis) {
        if (devis.getStatut() == StatutDevis.PROPOSE) {
            throw new IllegalArgumentException("Un devis clos ne peut pas avoir le statut PROPOSE : " + devis.getId());
        }
        int modifies = repository.cloturerSiPropose(devis.getId(), devis.getStatut(), devis.getClotureLe());
        if (modifies == 0) {
            throw ConflitDevisException.devisModifie();
        }
        return devis;
    }

    @Override
    public Optional<Devis> findById(UUID id) {
        return repository.findById(id).map(DevisPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Devis> findActifByDemandeId(UUID demandeId) {
        return repository.findByDemandeIdAndStatutIn(demandeId, STATUTS_ACTIFS).map(DevisPersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<Devis> findByDemandeId(UUID demandeId, Pagination pagination) {
        List<DevisEntity> lus = pagination.curseur()
            .map(apres -> repository.findHistoriqueApres(demandeId, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findHistorique(demandeId, Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.getProposeLe(), lu.getId()),
            DevisPersistenceAdapter::toDomain);
    }

    private static boolean estUneViolationDUnicite(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && VIOLATION_D_UNICITE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static DevisEntity toEntity(Devis d) {
        return DevisEntity.builder()
            .demandeId(d.getDemandeId())
            .prestataireId(d.getPrestataireId())
            .montantXof(d.getMontantXof())
            .description(d.getDescription())
            .statut(d.getStatut())
            .proposeLe(d.getProposeLe())
            .expireLe(d.getExpireLe())
            .clotureLe(d.getClotureLe())
            .build();
    }

    private static Devis toDomain(DevisEntity e) {
        return Devis.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .prestataireId(e.getPrestataireId())
            .montantXof(e.getMontantXof())
            .description(e.getDescription())
            .statut(e.getStatut())
            .proposeLe(e.getProposeLe())
            .expireLe(e.getExpireLe())
            .clotureLe(e.getClotureLe())
            .build();
    }
}

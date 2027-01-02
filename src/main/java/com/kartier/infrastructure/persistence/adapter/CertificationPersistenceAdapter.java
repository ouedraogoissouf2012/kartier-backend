package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.SaveCertificationPort;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.CertificationEntity;
import com.kartier.infrastructure.persistence.entity.EvenementCertificationEntity;
import com.kartier.infrastructure.persistence.repository.CertificationJpaRepository;
import com.kartier.infrastructure.persistence.repository.EvenementCertificationJpaRepository;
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
 * Persistance des dossiers de badge (#38). Les écritures laissent la base arbitrer les requêtes concurrentes :
 * <ul>
 *   <li>première demande : insertion ; une autre première demande déjà enregistrée viole la clé primaire, et cette
 *       violation d'unicité, elle seule, devient une {@link ConflitCertificationException} ;</li>
 *   <li>transition suivante : mise à jour conditionnelle sur le statut et la date de demande lus ; si une autre
 *       requête a déjà modifié le dossier, rien n'est écrit et c'est un conflit.</li>
 * </ul>
 * L'état courant et sa ligne d'historique sont écrits dans la même transaction, celle du use case
 * ({@link Propagation#MANDATORY}) : un dossier sans sa trace, ou une trace sans son dossier, est impossible. La ligne
 * d'historique n'est ajoutée qu'<strong>après</strong> l'écriture conditionnelle : une transition refusée pour
 * conflit n'en laisse aucune.
 */
@Component
@RequiredArgsConstructor
public class CertificationPersistenceAdapter implements LoadCertificationPort, SaveCertificationPort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private final CertificationJpaRepository repository;
    private final EvenementCertificationJpaRepository historiqueRepository;

    @Override
    public Optional<Certification> findByPrestataireId(UUID prestataireId) {
        return repository.findById(prestataireId).map(CertificationPersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<Certification> findByStatut(StatutCertification statut, Pagination pagination) {
        List<CertificationEntity> lus = pagination.curseur()
            .map(apres -> repository.findFileApres(statut, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findFile(statut, Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.getDemandeeLe(), lu.getPrestataireId()),
            CertificationPersistenceAdapter::toDomain);
    }

    @Override
    public List<EvenementCertification> findHistorique(UUID prestataireId) {
        return historiqueRepository.findHistorique(prestataireId).stream()
            .map(CertificationPersistenceAdapter::toDomain)
            .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Certification enregistrer(Certification avant, Certification apres) {
        if (!avant.getPrestataireId().equals(apres.getPrestataireId())) {
            throw new IllegalArgumentException("Une transition porte sur un seul dossier : " + avant.getPrestataireId()
                + " ≠ " + apres.getPrestataireId());
        }
        if (apres.getStatut() == StatutCertification.NON_DEMANDEE) {
            throw new IllegalArgumentException("Un dossier NON_DEMANDEE n'est jamais enregistré");
        }
        Certification enregistre = avant.getStatut() == StatutCertification.NON_DEMANDEE
            ? inserer(apres)
            : remplacer(avant, apres);
        historiqueRepository.save(toEntity(enregistre.evenementCourant()));
        return enregistre;
    }

    private Certification inserer(Certification certification) {
        try {
            // flush immédiat : la violation de la clé primaire surgit ici, où elle peut être traduite.
            return toDomain(repository.saveAndFlush(toEntity(certification)));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw ConflitCertificationException.demandeConcurrente();
            }
            throw violation;
        }
    }

    private Certification remplacer(Certification avant, Certification apres) {
        int modifies = repository.remplacerSiInchange(
            apres.getPrestataireId(), avant.getStatut(), avant.getDemandeeLe(),
            apres.getStatut(), apres.getDemandeeLe(), apres.getPriseEnRevueLe(), apres.getPriseEnRevuePar(),
            apres.getDecideeLe(), apres.getDecideePar(), apres.getMotifRefus());
        if (modifies == 0) {
            throw ConflitCertificationException.dossierModifie();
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

    private static CertificationEntity toEntity(Certification c) {
        return CertificationEntity.builder()
            .prestataireId(c.getPrestataireId())
            .statut(c.getStatut())
            .demandeeLe(c.getDemandeeLe())
            .priseEnRevueLe(c.getPriseEnRevueLe())
            .priseEnRevuePar(c.getPriseEnRevuePar())
            .decideeLe(c.getDecideeLe())
            .decideePar(c.getDecideePar())
            .motifRefus(c.getMotifRefus())
            .nouveau(true)
            .build();
    }

    private static EvenementCertificationEntity toEntity(EvenementCertification e) {
        return EvenementCertificationEntity.builder()
            .prestataireId(e.prestataireId())
            .statut(e.statut())
            .auteurId(e.auteurId())
            .motif(e.motif())
            .survenuLe(e.survenuLe())
            .build();
    }

    private static Certification toDomain(CertificationEntity e) {
        return Certification.builder()
            .prestataireId(e.getPrestataireId())
            .statut(e.getStatut())
            .demandeeLe(e.getDemandeeLe())
            .priseEnRevueLe(e.getPriseEnRevueLe())
            .priseEnRevuePar(e.getPriseEnRevuePar())
            .decideeLe(e.getDecideeLe())
            .decideePar(e.getDecideePar())
            .motifRefus(e.getMotifRefus())
            .build();
    }

    private static EvenementCertification toDomain(EvenementCertificationEntity e) {
        return new EvenementCertification(e.getPrestataireId(), e.getStatut(), e.getAuteurId(), e.getMotif(),
            e.getSurvenuLe());
    }
}

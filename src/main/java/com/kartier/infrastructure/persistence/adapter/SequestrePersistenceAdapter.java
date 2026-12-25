package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.infrastructure.persistence.entity.SequestreEntity;
import com.kartier.infrastructure.persistence.repository.SequestreJpaRepository;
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
 * Persistance des séquestres (#5). Les écritures laissent la base arbitrer les opérations concurrentes :
 * <ul>
 *   <li>{@link #ouvrir} : les contraintes d'unicité de V23 refusent un second séquestre sur une demande ou un devis ;
 *       cette violation devient une {@link ConflitSequestreException} ({@code SEQUESTRE_EXISTANT}) ;</li>
 *   <li>{@link #enregistrer} : mise à jour conditionnelle (statut et règlement lus) ; si une autre opération a déjà
 *       modifié le séquestre, rien n'est écrit et c'est un conflit. La seule unicité qu'une transition peut heurter est
 *       celle de la référence d'encaissement ({@code ENCAISSEMENT_EN_DOUBLE}).</li>
 * </ul>
 * Seules les violations d'unicité sont traduites : toute autre contrainte violée reste une erreur franche. Les écritures
 * exigent la transaction du use case ({@link Propagation#MANDATORY}), qui a verrouillé la demande.
 */
@Component
@RequiredArgsConstructor
public class SequestrePersistenceAdapter implements LoadSequestrePort, SaveSequestrePort {

    /** SQLSTATE standard (ISO/ANSI) d'une violation d'unicité, indépendant de la langue des messages du serveur. */
    private static final String VIOLATION_D_UNICITE = "23505";

    private final SequestreJpaRepository repository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Sequestre ouvrir(Sequestre nouveau) {
        if (nouveau.getId() != null) {
            throw new IllegalArgumentException("Un séquestre à ouvrir n'a pas encore d'identifiant : " + nouveau.getId());
        }
        try {
            // flush immédiat : la violation d'unicité éventuelle surgit ici, où elle peut être traduite.
            return toDomain(repository.saveAndFlush(toEntity(nouveau)));
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw new ConflitSequestreException(Motif.SEQUESTRE_EXISTANT,
                    "Cette demande a déjà un séquestre : rechargez-la avant de recommencer");
            }
            throw violation;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Sequestre enregistrer(Sequestre avant, Sequestre apres) {
        if (avant.getId() == null || !avant.getId().equals(apres.getId())) {
            throw new IllegalArgumentException("Une transition porte sur un seul séquestre enregistré : " + avant.getId()
                + " → " + apres.getId());
        }
        int modifies;
        try {
            modifies = avant.getReglement() == null ? enregistrerSansReglement(avant, apres) : enregistrerReglement(avant, apres);
        } catch (DataIntegrityViolationException violation) {
            if (estUneViolationDUnicite(violation)) {
                throw new ConflitSequestreException(Motif.ENCAISSEMENT_EN_DOUBLE,
                    "Cette référence de paiement est déjà enregistrée pour un autre séquestre : paiement non enregistré");
            }
            throw violation;
        }
        if (modifies == 0) {
            throw new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE,
                "Ce séquestre vient d'être modifié : rechargez-le avant de recommencer");
        }
        return apres;
    }

    private int enregistrerSansReglement(Sequestre avant, Sequestre apres) {
        Optional<Repartition> repartition = apres.getRepartition();
        return repository.enregistrerSiSansReglement(apres.getId(), avant.getStatut(), apres.getStatut(),
            apres.getReferenceEncaissement(), apres.getEncaisseLe(),
            apres.getMotifCloture(), apres.getClosLe(),
            repartition.map(Repartition::partPrestataireXof).orElse(null),
            repartition.map(Repartition::partClientXof).orElse(null),
            apres.getLitigeId(),
            apres.getReglement(), apres.getReferenceReglement(), apres.getReglementTransmisLe());
    }

    /** Un séquestre réglé est définitif : seul son règlement peut encore changer. */
    private int enregistrerReglement(Sequestre avant, Sequestre apres) {
        if (apres.getStatut() != avant.getStatut()) {
            throw new IllegalArgumentException("Un séquestre réglé ne change plus de statut : " + avant.getStatut() + " → "
                + apres.getStatut());
        }
        return repository.enregistrerReglementSi(apres.getId(), avant.getStatut(), avant.getReglement(),
            apres.getReglement(), apres.getReferenceReglement(), apres.getReglementTransmisLe());
    }

    @Override
    public Optional<Sequestre> findById(UUID id) {
        return repository.findById(id).map(SequestrePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Sequestre> findByDemandeId(UUID demandeId) {
        return repository.findByDemandeId(demandeId).map(SequestrePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<UUID> findDemandeIdDe(UUID sequestreId) {
        return repository.findDemandeIdById(sequestreId);
    }

    @Override
    public List<UUID> findIdsARegulariser(LocalDateTime clotureAuPlusTard, int limite) {
        return repository.findIdsARegulariser(clotureAuPlusTard, limite);
    }

    @Override
    public List<UUID> findIdsReglementATransmettre(int limite) {
        return repository.findIdsReglementATransmettre(limite);
    }

    private static boolean estUneViolationDUnicite(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && VIOLATION_D_UNICITE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static SequestreEntity toEntity(Sequestre s) {
        Optional<Repartition> repartition = s.getRepartition();
        return SequestreEntity.builder()
            .demandeId(s.getDemandeId())
            .devisId(s.getDevisId())
            .clientId(s.getClientId())
            .prestataireId(s.getPrestataireId())
            .montantXof(s.getMontantXof())
            .statut(s.getStatut())
            .creeLe(s.getCreeLe())
            .referenceEncaissement(s.getReferenceEncaissement())
            .encaisseLe(s.getEncaisseLe())
            .motifCloture(s.getMotifCloture())
            .closLe(s.getClosLe())
            .partPrestataireXof(repartition.map(Repartition::partPrestataireXof).orElse(null))
            .partClientXof(repartition.map(Repartition::partClientXof).orElse(null))
            .litigeId(s.getLitigeId())
            .reglement(s.getReglement())
            .referenceReglement(s.getReferenceReglement())
            .reglementTransmisLe(s.getReglementTransmisLe())
            .build();
    }

    private static Sequestre toDomain(SequestreEntity e) {
        Repartition repartition = e.getPartPrestataireXof() == null
            ? null
            : new Repartition(e.getPartPrestataireXof(), e.getPartClientXof());
        return Sequestre.builder()
            .id(e.getId())
            .demandeId(e.getDemandeId())
            .devisId(e.getDevisId())
            .clientId(e.getClientId())
            .prestataireId(e.getPrestataireId())
            .montantXof(e.getMontantXof())
            .statut(e.getStatut())
            .creeLe(e.getCreeLe())
            .referenceEncaissement(e.getReferenceEncaissement())
            .encaisseLe(e.getEncaisseLe())
            .motifCloture(e.getMotifCloture())
            .closLe(e.getClosLe())
            .repartition(repartition)
            .litigeId(e.getLitigeId())
            .reglement(e.getReglement())
            .referenceReglement(e.getReferenceReglement())
            .reglementTransmisLe(e.getReglementTransmisLe())
            .build();
    }
}

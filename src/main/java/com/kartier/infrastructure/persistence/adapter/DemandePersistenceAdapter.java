package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import com.kartier.infrastructure.persistence.repository.DemandeAvecNoms;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistance des demandes. Chaque lecture rend la demande et les noms de ses participants en une seule instruction SQL
 * ({@link DemandeJpaRepository#AVEC_NOMS}, #31) ; l'enregistrement ne relit aucun compte.
 */
@Component
@RequiredArgsConstructor
public class DemandePersistenceAdapter implements SaveDemandePort, LoadDemandePort, LockDemandePort {

    private final DemandeJpaRepository demandeRepository;

    /**
     * Les noms ne sont pas des colonnes de la demande : la demande rendue porte ceux de la demande reçue (voir
     * {@link SaveDemandePort#save}), sans relire les comptes (#31).
     */
    @Override
    public Demande save(Demande demande) {
        DemandeEntity entity = DemandeEntity.builder()
            .id(demande.getId())
            .clientId(demande.getClientId())
            .prestataireId(demande.getPrestataireId())
            .categorie(demande.getCategorie())
            .titre(demande.getTitre())
            .description(demande.getDescription())
            .adresse(demande.getAdresse())
            .latitude(demande.getLatitude())
            .longitude(demande.getLongitude())
            .statut(demande.getStatut())
            .build();

        DemandeEntity saved = demandeRepository.save(entity);
        return toDomain(saved, demande.getClientNom(), demande.getPrestataireNom());
    }

    @Override
    public Optional<Demande> findById(UUID id) {
        return demandeRepository.findAvecNomsById(id).map(DemandePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Demande> chargerEtVerrouiller(UUID demandeId) {
        return demandeRepository.findVerrouilleeAvecNomsById(demandeId).map(DemandePersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<Demande> findByClientId(UUID clientId, Pagination pagination) {
        List<DemandeAvecNoms> lues = pagination.curseur()
            .map(apres -> demandeRepository.findAvecNomsByClientIdApres(clientId, apres.date(), apres.id(),
                Tranches.limite(pagination)))
            .orElseGet(() -> demandeRepository.findAvecNomsByClientId(clientId, Tranches.limite(pagination)));
        return Tranches.de(lues, pagination, DemandePersistenceAdapter::position, DemandePersistenceAdapter::toDomain);
    }

    @Override
    public Tranche<Demande> findByPrestataireId(UUID prestataireId, Pagination pagination) {
        List<DemandeAvecNoms> lues = pagination.curseur()
            .map(apres -> demandeRepository.findAvecNomsByPrestataireIdApres(prestataireId, apres.date(), apres.id(),
                Tranches.limite(pagination)))
            .orElseGet(() -> demandeRepository.findAvecNomsByPrestataireId(prestataireId, Tranches.limite(pagination)));
        return Tranches.de(lues, pagination, DemandePersistenceAdapter::position, DemandePersistenceAdapter::toDomain);
    }

    /** Clé de tri des listes de demandes : date de création, puis identifiant. */
    private static Curseur position(DemandeAvecNoms lue) {
        return new Curseur(lue.demande().getCreatedAt(), lue.demande().getId());
    }

    private static Demande toDomain(DemandeAvecNoms lue) {
        return toDomain(lue.demande(), lue.clientNom(), lue.prestataireNom());
    }

    private static Demande toDomain(DemandeEntity e, String clientNom, String prestataireNom) {
        return Demande.builder()
            .id(e.getId())
            .clientId(e.getClientId())
            .clientNom(clientNom)
            .prestataireId(e.getPrestataireId())
            .prestataireNom(prestataireNom)
            .categorie(e.getCategorie())
            .titre(e.getTitre())
            .description(e.getDescription())
            .adresse(e.getAdresse())
            .latitude(e.getLatitude())
            .longitude(e.getLongitude())
            .statut(e.getStatut())
            .createdAt(e.getCreatedAt())
            .updatedAt(e.getUpdatedAt())
            .build();
    }
}

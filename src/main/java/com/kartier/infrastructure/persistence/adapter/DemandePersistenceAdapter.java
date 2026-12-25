package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DemandePersistenceAdapter implements SaveDemandePort, LoadDemandePort, LockDemandePort {

    private final DemandeJpaRepository demandeRepository;
    private final UserJpaRepository userRepository;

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
        return toDomain(saved);
    }

    @Override
    public Optional<Demande> findById(UUID id) {
        return demandeRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<Demande> chargerEtVerrouiller(UUID demandeId) {
        return demandeRepository.findVerrouilleeById(demandeId).map(this::toDomain);
    }

    @Override
    public List<Demande> findByClientId(UUID clientId) {
        return demandeRepository.findByClientId(clientId)
            .stream().map(this::toDomain).toList();
    }

    @Override
    public List<Demande> findByPrestataireId(UUID prestataireId) {
        return demandeRepository.findByPrestataireId(prestataireId)
            .stream().map(this::toDomain).toList();
    }

    private Demande toDomain(DemandeEntity e) {
        String clientNom = userRepository.findById(e.getClientId())
            .map(u -> u.getNom()).orElse(null);
        String prestataireNom = e.getPrestataireId() != null
            ? userRepository.findById(e.getPrestataireId()).map(u -> u.getNom()).orElse(null)
            : null;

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

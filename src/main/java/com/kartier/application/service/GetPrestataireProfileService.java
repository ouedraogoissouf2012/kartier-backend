package com.kartier.application.service;

import com.kartier.application.port.in.GetPrestataireProfileUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.ProfilePort;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetPrestataireProfileService implements GetPrestataireProfileUseCase {

    private final LoadUserPort loadUserPort;
    private final ProfilePort profilePort;

    public GetPrestataireProfileService(LoadUserPort loadUserPort, ProfilePort profilePort) {
        this.loadUserPort = loadUserPort;
        this.profilePort = profilePort;
    }

    @Override
    public PrestataireProfile execute(UUID prestataireId) {
        User user = loadUserPort.findById(prestataireId)
            .orElseThrow(() -> new RuntimeException("Utilisateur introuvable"));

        String quartierNom = user.getQuartierId() != null
            ? profilePort.findQuartierNom(user.getQuartierId())
            : null;

        return PrestataireProfile.builder()
            .id(user.getId())
            .nom(user.getNom())
            .email(user.getEmail())
            .telephone(user.getTelephone())
            .photoUrl(user.getPhotoUrl())
            .quartierId(user.getQuartierId())
            .quartierNom(quartierNom)
            .services(profilePort.findServicesByPrestataire(prestataireId))
            .evaluations(profilePort.findEvaluationsByEvalue(prestataireId))
            .noteMoyenne(profilePort.findNoteMoyenne(prestataireId))
            .nbEvaluations(profilePort.countEvaluations(prestataireId))
            .build();
    }
}

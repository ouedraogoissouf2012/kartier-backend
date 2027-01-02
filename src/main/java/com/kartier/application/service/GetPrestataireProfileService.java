package com.kartier.application.service;

import com.kartier.application.port.in.GetPrestataireProfileUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.ProfilePort;
import com.kartier.domain.exception.UtilisateurIntrouvableException;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Profil public d'un utilisateur. Ses évaluations reçues n'y figurent qu'une fois révélées (#7), à l'instant donné
 * par l'horloge : une note cachée par le double aveugle ne fuit ni dans la liste, ni dans la moyenne, ni dans le
 * nombre d'évaluations.
 *
 * <p>Le badge « Artisan Certifié Kartier » (#38) y figure : c'est là qu'un visiteur le voit. Il est lu sur le dossier de
 * certification, et non sur {@code users.verifie} — cette colonne sert la métrique VERIFICATION du Trust Score (#6) et
 * reste basculable à la main par un administrateur, donc elle ne prouve pas qu'une demande a été examinée.
 */
@Service
@Transactional(readOnly = true)
public class GetPrestataireProfileService implements GetPrestataireProfileUseCase {

    private final LoadUserPort loadUserPort;
    private final ProfilePort profilePort;
    private final LoadCertificationPort loadCertificationPort;
    private final Clock horloge;

    public GetPrestataireProfileService(LoadUserPort loadUserPort, ProfilePort profilePort,
                                        LoadCertificationPort loadCertificationPort, Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.profilePort = profilePort;
        this.loadCertificationPort = loadCertificationPort;
        this.horloge = horloge;
    }

    @Override
    public PrestataireProfile execute(UUID prestataireId) {
        // Identifiant inconnu : 404 (#28). Le contrôle du rôle et des données de contact du profil public relève de #81.
        User user = loadUserPort.findById(prestataireId).orElseThrow(UtilisateurIntrouvableException::new);

        LocalDateTime maintenant = LocalDateTime.now(horloge);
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
            .evaluations(profilePort.findEvaluationsReveleesByEvalue(prestataireId, maintenant))
            .noteMoyenne(profilePort.findNoteMoyenneRevelee(prestataireId, maintenant))
            .nbEvaluations(profilePort.countEvaluationsRevelees(prestataireId, maintenant))
            .certifie(loadCertificationPort.findByPrestataireId(prestataireId)
                .filter(Certification::porteLeBadge)
                .isPresent())
            .build();
    }
}

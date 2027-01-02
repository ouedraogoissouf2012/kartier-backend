package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.PreferencesNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;
import com.kartier.infrastructure.persistence.entity.CanalRefuseEntity;
import com.kartier.infrastructure.persistence.repository.CanalRefuseJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Canaux refusés par un utilisateur (#39), une ligne par refus. Un utilisateur qui n'a rien réglé n'a aucune ligne :
 * {@link #findByUtilisateurId} rend alors un ensemble vide de refus, et non l'absence de réponse — c'est à l'appelant
 * de savoir que « aucun refus » est aussi un réglage valide.
 *
 * <p>{@link #enregistrer} remplace les refus en bloc : les anciens sont effacés, les nouveaux insérés. C'est le
 * réglage entier que l'utilisateur soumet, et un remplacement partiel laisserait des refus orphelins d'un canal
 * retiré de l'énumération.
 */
@Component
@RequiredArgsConstructor
public class PreferencesNotificationPersistenceAdapter implements PreferencesNotificationPort {

    private final CanalRefuseJpaRepository repository;
    private final Clock horloge;

    @Override
    public Optional<PreferencesNotification> findByUtilisateurId(UUID utilisateurId) {
        List<CanalNotification> refuses = repository.canauxRefuses(utilisateurId);
        if (refuses.isEmpty()) {
            return Optional.empty();
        }
        EnumSet<CanalNotification> ensemble = EnumSet.noneOf(CanalNotification.class);
        ensemble.addAll(refuses);
        return Optional.of(new PreferencesNotification(utilisateurId, ensemble));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PreferencesNotification enregistrer(PreferencesNotification preferences) {
        repository.effacerLesRefus(preferences.utilisateurId());
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        repository.saveAll(preferences.refuses().stream()
            .map(canal -> CanalRefuseEntity.builder()
                .cle(new CanalRefuseEntity.Cle(preferences.utilisateurId(), canal))
                .refuseLe(maintenant)
                .build())
            .toList());
        return preferences;
    }
}

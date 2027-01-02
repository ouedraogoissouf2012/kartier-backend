package com.kartier.application.service;

import com.kartier.application.port.in.ListerNotificationsAEscaladerUseCase;
import com.kartier.application.port.out.LoadEscaladeNotificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Les notifications dont un barreau de la cascade peut être dû (#39), la plus ancienne d'abord, bornées à un lot.
 *
 * <p>La borne tient le travail d'un passage de la planification, quel que soit le retard accumulé : un arrêt de
 * plusieurs heures ne produit pas un passage interminable, il produit plusieurs passages bornés. C'est la même
 * précaution que pour les séquestres (#5).
 */
@Service
@Transactional(readOnly = true)
public class ListerNotificationsAEscaladerService implements ListerNotificationsAEscaladerUseCase {

    private final LoadEscaladeNotificationPort loadEscaladeNotificationPort;
    private final Clock horloge;
    private final int tailleDuLot;

    public ListerNotificationsAEscaladerService(LoadEscaladeNotificationPort loadEscaladeNotificationPort, Clock horloge,
                                                @Value("${kartier.notifications.escalade.lot:200}") int tailleDuLot) {
        this.loadEscaladeNotificationPort = loadEscaladeNotificationPort;
        this.horloge = horloge;
        if (tailleDuLot < 1) {
            throw new IllegalArgumentException("kartier.notifications.escalade.lot doit valoir au moins 1 : " + tailleDuLot);
        }
        this.tailleDuLot = tailleDuLot;
    }

    @Override
    public List<UUID> execute() {
        return loadEscaladeNotificationPort.aEscalader(LocalDateTime.now(horloge), tailleDuLot);
    }
}

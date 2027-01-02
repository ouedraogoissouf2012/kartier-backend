package com.kartier.application.service;

import com.kartier.application.port.in.MarkNotificationsLuesUseCase;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * La requête de mise à jour groupée exige une transaction : elle était déclarée sur le contrôleur.
 *
 * <p>L'ouverture est datée depuis #39 : c'est elle qui arrête la cascade push → SMS → WhatsApp. La date vient de
 * l'horloge injectée, non de la base : le même instant sert à toutes les notifications d'un même appel.
 */
@Service
@Transactional
public class MarkNotificationsLuesService implements MarkNotificationsLuesUseCase {

    private final MarkNotificationsLuesPort markNotificationsLuesPort;
    private final Clock horloge;

    public MarkNotificationsLuesService(MarkNotificationsLuesPort markNotificationsLuesPort, Clock horloge) {
        this.markNotificationsLuesPort = markNotificationsLuesPort;
        this.horloge = horloge;
    }

    @Override
    public void execute(UUID destinataireId) {
        markNotificationsLuesPort.marquerToutesLues(destinataireId, LocalDateTime.now(horloge));
    }
}

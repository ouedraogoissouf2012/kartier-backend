package com.kartier.application.service;

import com.kartier.application.port.in.MarkNotificationsLuesUseCase;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** La requête de mise à jour groupée exige une transaction : elle était déclarée sur le contrôleur. */
@Service
@Transactional
public class MarkNotificationsLuesService implements MarkNotificationsLuesUseCase {

    private final MarkNotificationsLuesPort markNotificationsLuesPort;

    public MarkNotificationsLuesService(MarkNotificationsLuesPort markNotificationsLuesPort) {
        this.markNotificationsLuesPort = markNotificationsLuesPort;
    }

    @Override
    public void execute(UUID destinataireId) {
        markNotificationsLuesPort.marquerToutesLues(destinataireId);
    }
}

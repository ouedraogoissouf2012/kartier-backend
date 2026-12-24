package com.kartier.application.service;

import com.kartier.application.port.in.CountNotificationsNonLuesUseCase;
import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class CountNotificationsNonLuesService implements CountNotificationsNonLuesUseCase {

    private final LoadNotificationsRecuesPort loadNotificationsRecuesPort;

    public CountNotificationsNonLuesService(LoadNotificationsRecuesPort loadNotificationsRecuesPort) {
        this.loadNotificationsRecuesPort = loadNotificationsRecuesPort;
    }

    @Override
    public long execute(UUID destinataireId) {
        return loadNotificationsRecuesPort.countNonLues(destinataireId);
    }
}

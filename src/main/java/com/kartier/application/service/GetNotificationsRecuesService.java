package com.kartier.application.service;

import com.kartier.application.port.in.GetNotificationsRecuesUseCase;
import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.domain.model.NotificationRecue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetNotificationsRecuesService implements GetNotificationsRecuesUseCase {

    private final LoadNotificationsRecuesPort loadNotificationsRecuesPort;

    public GetNotificationsRecuesService(LoadNotificationsRecuesPort loadNotificationsRecuesPort) {
        this.loadNotificationsRecuesPort = loadNotificationsRecuesPort;
    }

    @Override
    public List<NotificationRecue> execute(UUID destinataireId) {
        return loadNotificationsRecuesPort.findByDestinataire(destinataireId);
    }
}

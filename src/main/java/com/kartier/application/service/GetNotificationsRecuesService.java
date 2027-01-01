package com.kartier.application.service;

import com.kartier.application.port.in.GetNotificationsRecuesUseCase;
import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetNotificationsRecuesService implements GetNotificationsRecuesUseCase {

    private final LoadNotificationsRecuesPort loadNotificationsRecuesPort;

    public GetNotificationsRecuesService(LoadNotificationsRecuesPort loadNotificationsRecuesPort) {
        this.loadNotificationsRecuesPort = loadNotificationsRecuesPort;
    }

    @Override
    public Tranche<NotificationRecue> execute(Query query) {
        return loadNotificationsRecuesPort.findByDestinataire(query.destinataireId(), query.pagination());
    }
}

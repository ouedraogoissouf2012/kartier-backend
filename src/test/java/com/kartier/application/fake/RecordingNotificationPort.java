package com.kartier.application.fake;

import com.kartier.application.port.out.NotificationPort;
import com.kartier.domain.model.Notification;

import java.util.ArrayList;
import java.util.List;

/** Implémentation de test de {@link NotificationPort} qui enregistre les envois. */
public class RecordingNotificationPort implements NotificationPort {

    private final List<Notification> envoyees = new ArrayList<>();

    @Override
    public void send(Notification notification) {
        envoyees.add(notification);
    }

    public List<Notification> envoyees() {
        return List.copyOf(envoyees);
    }
}

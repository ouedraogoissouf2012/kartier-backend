package com.kartier.application.service;

import com.kartier.application.fake.InMemoryNotificationsRecues;
import com.kartier.domain.model.NotificationRecue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GetNotificationsRecuesServiceTest {

    private static final UUID MOI = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();

    private InMemoryNotificationsRecues boite;
    private GetNotificationsRecuesService service;

    @BeforeEach
    void setUp() {
        boite = new InMemoryNotificationsRecues();
        service = new GetNotificationsRecuesService(boite);
    }

    @Test
    @DisplayName("renvoie mes notifications, lues ou non, les plus récentes d'abord ; jamais celles des autres")
    void renvoieMesNotifications() {
        NotificationRecue ancienne = notification("Demande acceptée", true, 1);
        NotificationRecue recente = notification("Nouvelle demande", false, 2);
        boite.existe(MOI, ancienne);
        boite.existe(MOI, recente);
        boite.existe(AUTRE, notification("Pas pour moi", false, 3));

        assertThat(service.execute(MOI)).containsExactly(recente, ancienne);
    }

    @Test
    @DisplayName("aucune notification : liste vide")
    void aucuneNotification() {
        boite.existe(AUTRE, notification("Pas pour moi", false, 3));

        assertThat(service.execute(MOI)).isEmpty();
    }

    static NotificationRecue notification(String titre, boolean lue, int jour) {
        return new NotificationRecue(UUID.randomUUID(), titre, titre + " : Fuite", lue,
            LocalDateTime.of(2026, 4, jour, 8, 0));
    }
}

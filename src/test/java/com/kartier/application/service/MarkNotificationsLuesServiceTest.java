package com.kartier.application.service;

import com.kartier.application.fake.InMemoryNotificationsRecues;
import com.kartier.domain.model.NotificationRecue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.kartier.application.service.GetNotificationsRecuesServiceTest.notification;
import static org.assertj.core.api.Assertions.assertThat;

class MarkNotificationsLuesServiceTest {

    private static final UUID MOI = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();

    private InMemoryNotificationsRecues boite;
    private MarkNotificationsLuesService service;

    @BeforeEach
    void setUp() {
        boite = new InMemoryNotificationsRecues();
        service = new MarkNotificationsLuesService(boite);
    }

    @Test
    @DisplayName("toutes mes notifications passent à lue")
    void marqueToutesMesNotifications() {
        boite.existe(MOI, notification("A", false, 1));
        boite.existe(MOI, notification("B", true, 2));

        service.execute(MOI);

        assertThat(boite.de(MOI)).hasSize(2).allMatch(NotificationRecue::lue);
    }

    @Test
    @DisplayName("les notifications des autres utilisateurs ne changent pas")
    void neToucheQuAuxMiennes() {
        boite.existe(MOI, notification("A", false, 1));
        boite.existe(AUTRE, notification("D", false, 4));

        service.execute(MOI);

        assertThat(boite.de(AUTRE)).singleElement().extracting(NotificationRecue::lue).isEqualTo(false);
    }
}

package com.kartier.application.service;

import com.kartier.application.fake.InMemoryNotificationsRecues;
import com.kartier.domain.model.NotificationRecue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.kartier.application.service.GetNotificationsRecuesServiceTest.notification;
import static org.assertj.core.api.Assertions.assertThat;

class MarkNotificationsLuesServiceTest {

    private static final UUID MOI = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryNotificationsRecues boite;
    private MarkNotificationsLuesService service;

    @BeforeEach
    void setUp() {
        boite = new InMemoryNotificationsRecues();
        service = new MarkNotificationsLuesService(boite,
            Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("toutes mes notifications passent à lue")
    void marqueToutesMesNotifications() {
        boite.existe(MOI, notification("A", false, 1));
        boite.existe(MOI, notification("B", true, 2));

        service.execute(MOI);

        assertThat(boite.de(MOI)).hasSize(2).allMatch(NotificationRecue::lue);
    }

    /**
     * L'ouverture est datée depuis #39 : c'est cette date qui arrête la cascade push → SMS → WhatsApp. Sans elle,
     * une notification lue continuerait de relancer son destinataire.
     */
    @Test
    @DisplayName("l'ouverture est datee par l'horloge de l'application, pas par la base (#39)")
    void ouvertureDatee() {
        boite.existe(MOI, notification("A", false, 1));

        service.execute(MOI);

        assertThat(boite.ouvertureDe(MOI)).isEqualTo(MAINTENANT);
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

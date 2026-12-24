package com.kartier.application.service;

import com.kartier.application.fake.InMemoryNotificationsRecues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.kartier.application.service.GetNotificationsRecuesServiceTest.notification;
import static org.assertj.core.api.Assertions.assertThat;

class CountNotificationsNonLuesServiceTest {

    private static final UUID MOI = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();

    private InMemoryNotificationsRecues boite;
    private CountNotificationsNonLuesService service;

    @BeforeEach
    void setUp() {
        boite = new InMemoryNotificationsRecues();
        service = new CountNotificationsNonLuesService(boite);
    }

    @Test
    @DisplayName("compte seulement mes notifications non lues")
    void compteMesNonLues() {
        boite.existe(MOI, notification("A", false, 1));
        boite.existe(MOI, notification("B", false, 2));
        boite.existe(MOI, notification("C", true, 3));
        boite.existe(AUTRE, notification("D", false, 4));

        assertThat(service.execute(MOI)).isEqualTo(2);
    }

    @Test
    @DisplayName("tout est lu, ou rien n'a été reçu : zéro")
    void zero() {
        boite.existe(MOI, notification("C", true, 3));

        assertThat(service.execute(MOI)).isZero();
        assertThat(service.execute(AUTRE)).isZero();
    }
}

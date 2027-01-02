package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryEscaladeNotifications;
import com.kartier.application.fake.InMemoryEscaladeNotifications.Entree;
import com.kartier.application.fake.InMemoryPreferencesNotification;
import com.kartier.domain.model.notification.CanalNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** File d'escalade (#39) : les non lues de la fenêtre, la plus ancienne d'abord, bornées à un lot. */
class ListerNotificationsAEscaladerServiceTest {

    private static final UUID DESTINATAIRE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 12, 0);

    private InMemoryEscaladeNotifications boite;
    private HorlogeDeTest horloge;

    @BeforeEach
    void setUp() {
        boite = new InMemoryEscaladeNotifications(new InMemoryPreferencesNotification());
        horloge = new HorlogeDeTest(MAINTENANT);
    }

    private ListerNotificationsAEscaladerService service(int lot) {
        return new ListerNotificationsAEscaladerService(boite, horloge, lot);
    }

    private UUID notification(LocalDateTime creeeLe, LocalDateTime lueLe) {
        UUID id = UUID.randomUUID();
        boite.existe(new Entree(id, DESTINATAIRE, "Titre", "Message", creeeLe, lueLe));
        return id;
    }

    @Test
    @DisplayName("la plus ancienne d'abord, sans les notifications lues")
    void fileOrdonnee() {
        UUID ancienne = notification(MAINTENANT.minusMinutes(90), null);
        UUID recente = notification(MAINTENANT.minusMinutes(5), null);
        notification(MAINTENANT.minusMinutes(30), MAINTENANT.minusMinutes(20));

        assertThat(service(50).execute()).containsExactly(ancienne, recente);
    }

    @Test
    @DisplayName("le lot borne le travail d'un passage, quel que soit le retard accumule")
    void lotBorne() {
        for (int i = 10; i > 0; i--) {
            notification(MAINTENANT.minusMinutes(i), null);
        }

        assertThat(service(3).execute()).hasSize(3);
        assertThat(service(50).execute()).hasSize(10);
    }

    /**
     * Sans la fenêtre, un arrêt prolongé de la planification produirait au redémarrage une salve de SMS et de
     * WhatsApp sur chaque notification non lue de la période.
     */
    @Test
    @DisplayName("les notifications hors de la fenetre d'escalade ne sont pas dans la file")
    void horsFenetre() {
        UUID dansLaFenetre = notification(MAINTENANT.minus(CanalNotification.FENETRE_D_ESCALADE), null);
        notification(MAINTENANT.minus(CanalNotification.FENETRE_D_ESCALADE).minusMinutes(1), null);

        assertThat(service(50).execute()).containsExactly(dansLaFenetre);
    }

    @Test
    @DisplayName("une notification dont tous les canaux ont ete tentes sort de la file")
    void cascadeEpuisee() {
        UUID epuisee = notification(MAINTENANT.minusMinutes(90), null);
        for (CanalNotification canal : CanalNotification.escalades()) {
            boite.dejaTente(epuisee, canal, MAINTENANT.minusMinutes(60));
        }
        UUID enCours = notification(MAINTENANT.minusMinutes(80), null);
        boite.dejaTente(enCours, CanalNotification.PUSH, MAINTENANT.minusMinutes(80));

        assertThat(service(50).execute()).containsExactly(enCours);
    }

    @Test
    @DisplayName("un lot nul ou negatif est une erreur de configuration, constatee au demarrage")
    void lotInvalide() {
        assertThatThrownBy(() -> service(0)).isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("kartier.notifications.escalade.lot");
        assertThatThrownBy(() -> service(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}

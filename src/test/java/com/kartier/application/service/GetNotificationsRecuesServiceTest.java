package com.kartier.application.service;

import com.kartier.application.fake.InMemoryNotificationsRecues;
import com.kartier.application.port.in.GetNotificationsRecuesUseCase.Query;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

        assertThat(service.execute(new Query(MOI, Pagination.premiere())).elements()).containsExactly(recente, ancienne);
    }

    @Test
    @DisplayName("la pagination demandée est appliquée : taille, puis page suivante après le curseur (#32)")
    void pagination() {
        NotificationRecue premiere = notification("Première", true, 1);
        NotificationRecue deuxieme = notification("Deuxième", true, 2);
        NotificationRecue troisieme = notification("Troisième", false, 3);
        boite.existe(MOI, premiere);
        boite.existe(MOI, deuxieme);
        boite.existe(MOI, troisieme);

        Tranche<NotificationRecue> page1 = service.execute(new Query(MOI, new Pagination(2, null)));
        Tranche<NotificationRecue> page2 = service.execute(new Query(MOI, new Pagination(2, page1.suivant())));

        assertThat(page1.elements()).containsExactly(troisieme, deuxieme);
        assertThat(page2.elements()).containsExactly(premiere);
        assertThat(page2.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("aucune notification : page vide")
    void aucuneNotification() {
        boite.existe(AUTRE, notification("Pas pour moi", false, 3));

        assertThat(service.execute(new Query(MOI, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("pagination obligatoire")
    void paginationObligatoire() {
        assertThatThrownBy(() -> new Query(MOI, null)).isInstanceOf(NullPointerException.class);
    }

    static NotificationRecue notification(String titre, boolean lue, int jour) {
        return new NotificationRecue(UUID.randomUUID(), titre, titre + " : Fuite", lue,
            LocalDateTime.of(2026, 4, jour, 8, 0));
    }
}

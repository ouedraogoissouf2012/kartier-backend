package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationsRecuesPersistenceAdapterTest {

    private static final UUID DESTINATAIRE = UUID.randomUUID();

    @Mock
    private NotificationJpaRepository repository;

    @InjectMocks
    private NotificationsRecuesPersistenceAdapter adapter;

    @Test
    @DisplayName("première page : la requête triée, bornée à taille + 1, recopie chaque champ")
    void litEtConvertitLesNotifications() {
        UUID id = UUID.randomUUID();
        LocalDateTime creee = LocalDateTime.of(2026, 4, 2, 8, 0);
        when(repository.findRecues(DESTINATAIRE, Limit.of(51))).thenReturn(List.of(notification(id, creee)));

        Tranche<NotificationRecue> lues = adapter.findByDestinataire(DESTINATAIRE, Pagination.premiere());

        assertThat(lues.elements()).containsExactly(
            new NotificationRecue(id, "Demande acceptée", "Demande acceptée : Fuite", true, creee));
        assertThat(lues.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("page suivante : la requête après la position ; une ligne de trop donne le curseur de la dernière rendue")
    void pageSuivante() {
        LocalDateTime creee = LocalDateTime.of(2026, 4, 2, 8, 0);
        Curseur apres = new Curseur(creee.plusDays(1), UUID.randomUUID());
        UUID rendue = UUID.randomUUID();
        when(repository.findRecuesApres(DESTINATAIRE, apres.date(), apres.id(), Limit.of(2)))
            .thenReturn(List.of(notification(rendue, creee), notification(UUID.randomUUID(), creee.minusDays(1))));

        Tranche<NotificationRecue> lues = adapter.findByDestinataire(DESTINATAIRE, new Pagination(1, apres));

        assertThat(lues.elements()).extracting(NotificationRecue::id).containsExactly(rendue);
        assertThat(lues.suivant()).isEqualTo(new Curseur(creee, rendue));
    }

    private static NotificationEntity notification(UUID id, LocalDateTime creee) {
        return NotificationEntity.builder()
            .id(id).userId(DESTINATAIRE).titre("Demande acceptée")
            .message("Demande acceptée : Fuite").lue(true).createdAt(creee)
            .build();
    }

    @Test
    @DisplayName("le compteur de non lues est celui de la base pour ce destinataire")
    void compteLesNonLues() {
        when(repository.countByUserIdAndLueFalse(DESTINATAIRE)).thenReturn(7L);

        assertThat(adapter.countNonLues(DESTINATAIRE)).isEqualTo(7L);
    }

    @Test
    @DisplayName("tout marquer comme lu s'applique au seul destinataire, à la date donnée (#39)")
    void marqueToutesLues() {
        LocalDateTime ouverture = LocalDateTime.of(2027, 1, 2, 10, 0);

        adapter.marquerToutesLues(DESTINATAIRE, ouverture);

        verify(repository).marquerToutesLues(DESTINATAIRE, ouverture);
    }
}

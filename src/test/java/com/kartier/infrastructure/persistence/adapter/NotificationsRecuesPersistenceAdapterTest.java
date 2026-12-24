package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.NotificationRecue;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    @DisplayName("lit les notifications du destinataire par la requête triée et recopie chaque champ")
    void litEtConvertitLesNotifications() {
        UUID id = UUID.randomUUID();
        LocalDateTime creee = LocalDateTime.of(2026, 4, 2, 8, 0);
        when(repository.findByUserIdOrderByCreatedAtDesc(DESTINATAIRE)).thenReturn(List.of(
            NotificationEntity.builder()
                .id(id).userId(DESTINATAIRE).titre("Demande acceptée")
                .message("Demande acceptée : Fuite").lue(true).createdAt(creee)
                .build()));

        assertThat(adapter.findByDestinataire(DESTINATAIRE)).containsExactly(
            new NotificationRecue(id, "Demande acceptée", "Demande acceptée : Fuite", true, creee));
    }

    @Test
    @DisplayName("le compteur de non lues est celui de la base pour ce destinataire")
    void compteLesNonLues() {
        when(repository.countByUserIdAndLueFalse(DESTINATAIRE)).thenReturn(7L);

        assertThat(adapter.countNonLues(DESTINATAIRE)).isEqualTo(7L);
    }

    @Test
    @DisplayName("tout marquer comme lu s'applique au seul destinataire")
    void marqueToutesLues() {
        adapter.marquerToutesLues(DESTINATAIRE);

        verify(repository).marquerToutesLues(DESTINATAIRE);
    }
}

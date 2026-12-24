package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.Notification;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class InAppNotificationAdapterTest {

    @Mock
    private NotificationJpaRepository repository;

    @InjectMocks
    private InAppNotificationAdapter adapter;

    @Test
    @DisplayName("une notification envoyée est enregistrée non lue dans la boîte in-app du destinataire")
    void enregistreLaNotificationNonLue() {
        UUID destinataire = UUID.randomUUID();

        adapter.send(new Notification(destinataire, "Nouvelle demande", "Vous avez reçu une demande"));

        ArgumentCaptor<NotificationEntity> captor = ArgumentCaptor.forClass(NotificationEntity.class);
        verify(repository).save(captor.capture());
        NotificationEntity enregistree = captor.getValue();
        assertThat(enregistree.getId()).isNull();
        assertThat(enregistree.getUserId()).isEqualTo(destinataire);
        assertThat(enregistree.getTitre()).isEqualTo("Nouvelle demande");
        assertThat(enregistree.getMessage()).isEqualTo("Vous avez reçu une demande");
        assertThat(enregistree.isLue()).isFalse();
    }
}

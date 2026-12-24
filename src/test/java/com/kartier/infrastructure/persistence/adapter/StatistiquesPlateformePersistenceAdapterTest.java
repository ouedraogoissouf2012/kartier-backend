package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.StatistiquesPlateforme;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatistiquesPlateformePersistenceAdapterTest {

    @Mock
    private UserJpaRepository users;

    @Mock
    private ServiceOffertJpaRepository services;

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private StatistiquesPlateformePersistenceAdapter adapter;

    @Test
    @DisplayName("chaque indicateur provient de sa propre requête de comptage")
    void chaqueIndicateurVientDeSaRequete() {
        // Valeurs toutes différentes : une inversion entre deux indicateurs ferait échouer le test.
        when(users.count()).thenReturn(12L);
        when(users.countByRole(UserRole.PRESTATAIRE)).thenReturn(5L);
        when(users.countByRole(UserRole.CLIENT)).thenReturn(6L);
        when(services.count()).thenReturn(9L);
        when(demandes.count()).thenReturn(30L);

        assertThat(adapter.load()).isEqualTo(new StatistiquesPlateforme(12, 5, 6, 9, 30));
    }
}

package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.infrastructure.persistence.repository.CohortesJpaRepository;
import com.kartier.infrastructure.persistence.repository.CohortesJpaRepository.LigneCohorte;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Effectifs des cohortes (#17) : une seule requête, paramétrée par les rôles qui forment des cohortes et par les fenêtres
 * des jalons du domaine ; une ligne par mois d'inscription et par rôle.
 */
@ExtendWith(MockitoExtension.class)
class EffectifsCohortesPersistenceAdapterTest {

    private static final LocalDateTime DEBUT = LocalDateTime.of(2026, 1, 1, 0, 0);
    private static final LocalDateTime FIN = LocalDateTime.of(2027, 1, 1, 0, 0);
    private static final List<String> ROLES = List.of("CLIENT", "PRESTATAIRE");

    @Mock
    private CohortesJpaRepository repository;

    @InjectMocks
    private EffectifsCohortesPersistenceAdapter adapter;

    @Test
    @DisplayName("une ligne par mois et par rôle ; fenêtres des jalons et rôles des cohortes transmis à la requête")
    void effectifs() {
        when(repository.releverInscritsEntre(DEBUT, FIN, ROLES, 0, 30, 30, 60, 60, 90)).thenReturn(List.of(
            new Ligne(2026, 8, "CLIENT", 10L, 4L, 2L, 1L),
            new Ligne(2026, 8, "PRESTATAIRE", 2L, 2L, 1L, 0L),
            new Ligne(2026, 12, "CLIENT", 7L, 7L, 0L, 0L)));

        List<EffectifsCohorte> effectifs = adapter.loadInscritsEntre(DEBUT, FIN);

        assertThat(effectifs).containsExactly(
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.CLIENT, 10, actifs(4, 2, 1)),
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.PRESTATAIRE, 2, actifs(2, 1, 0)),
            new EffectifsCohorte(YearMonth.of(2026, 12), UserRole.CLIENT, 7, actifs(7, 0, 0)));
        verify(repository).releverInscritsEntre(DEBUT, FIN, ROLES, 0, 30, 30, 60, 60, 90);
        verifyNoMoreInteractions(repository);
    }

    @Test
    @DisplayName("aucun inscrit dans la plage : aucun effectif")
    void aucun() {
        when(repository.releverInscritsEntre(DEBUT, FIN, ROLES, 0, 30, 30, 60, 60, 90)).thenReturn(List.of());

        assertThat(adapter.loadInscritsEntre(DEBUT, FIN)).isEmpty();
    }

    @Test
    @DisplayName("ligne incohérente (administrateur, plus d'actifs que d'inscrits) : refusée, jamais publiée")
    void ligneIncoherente() {
        when(repository.releverInscritsEntre(DEBUT, FIN, ROLES, 0, 30, 30, 60, 60, 90))
            .thenReturn(List.of(new Ligne(2026, 8, "ADMIN", 1L, 0L, 0L, 0L)))
            .thenReturn(List.of(new Ligne(2026, 8, "CLIENT", 1L, 2L, 0L, 0L)));

        assertThatThrownBy(() -> adapter.loadInscritsEntre(DEBUT, FIN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.loadInscritsEntre(DEBUT, FIN)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Map<JalonRetention, Long> actifs(long j30, long j60, long j90) {
        return Map.of(JalonRetention.J30, j30, JalonRetention.J60, j60, JalonRetention.J90, j90);
    }

    private record Ligne(Integer getAnnee, Integer getMois, String getRole, Long getInscrits, Long getActifsJ30,
                         Long getActifsJ60, Long getActifsJ90) implements LigneCohorte {
    }
}

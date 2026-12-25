package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Cumul des évaluations reçues par le Trust Score : seules celles révélées à l'instant donné (#7). */
@ExtendWith(MockitoExtension.class)
class StatistiquesEvaluationsPersistenceAdapterTest {

    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final LocalDateTime INSTANT = LocalDateTime.of(2026, 12, 21, 8, 0);

    @Mock
    private EvaluationJpaRepository evaluations;

    @InjectMocks
    private StatistiquesEvaluationsPersistenceAdapter adapter;

    @Test
    @DisplayName("nombre et somme des notes viennent d'une seule requête d'agrégation, pour l'évalué et l'instant demandés")
    void uneRequeteDAgregation() {
        // Valeurs différentes : inverser nombre et somme donnerait une statistique incohérente (refusée).
        when(evaluations.cumulerNotesRecues(PRESTATAIRE, INSTANT)).thenReturn(new Cumul(4, 17));

        assertThat(adapter.loadReveleesRecuesPar(PRESTATAIRE, INSTANT)).isEqualTo(new StatistiquesEvaluations(4, 17));

        verify(evaluations).cumulerNotesRecues(PRESTATAIRE, INSTANT);
        verifyNoMoreInteractions(evaluations);
    }

    @Test
    @DisplayName("aucune évaluation : la requête renvoie 0 et 0, l'adapter aussi")
    void aucuneEvaluation() {
        when(evaluations.cumulerNotesRecues(PRESTATAIRE, INSTANT)).thenReturn(new Cumul(0, 0));

        assertThat(adapter.loadReveleesRecuesPar(PRESTATAIRE, INSTANT)).isEqualTo(new StatistiquesEvaluations(0, 0));
    }

    private record Cumul(long nombre, long sommeNotes) implements CumulNotes {
        @Override
        public long getNombre() {
            return nombre;
        }

        @Override
        public long getSommeNotes() {
            return sommeNotes;
        }
    }
}

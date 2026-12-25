package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotes;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotesParEvalue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Cumul des évaluations reçues par le Trust Score : seules celles révélées à l'instant donné (#7), pour un évalué ou
 * pour un lot (recherche classée, #13).
 */
@ExtendWith(MockitoExtension.class)
class StatistiquesEvaluationsPersistenceAdapterTest {

    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID AUTRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID SANS_NOTE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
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

    @Test
    @DisplayName("lot : une seule requête pour tous les évalués, chaque cumul rattaché à son évalué, zéro pour qui n'a pas de ligne")
    void lotUneRequete() {
        Set<UUID> evalues = new LinkedHashSet<>(List.of(PRESTATAIRE, AUTRE, SANS_NOTE));
        when(evaluations.cumulerNotesRecuesParLot(evalues, INSTANT)).thenReturn(List.of(
            new CumulDe(AUTRE, 2, 3),
            new CumulDe(PRESTATAIRE, 4, 17)));

        assertThat(adapter.loadReveleesRecuesParLot(evalues, INSTANT)).containsExactly(
            entry(PRESTATAIRE, new StatistiquesEvaluations(4, 17)),
            entry(AUTRE, new StatistiquesEvaluations(2, 3)),
            entry(SANS_NOTE, new StatistiquesEvaluations(0, 0)));

        verify(evaluations).cumulerNotesRecuesParLot(evalues, INSTANT);
        verifyNoMoreInteractions(evaluations);
    }

    @Test
    @DisplayName("lot vide : aucune requête, aucune entrée")
    void lotVide() {
        assertThat(adapter.loadReveleesRecuesParLot(Set.of(), INSTANT)).isEmpty();

        verifyNoMoreInteractions(evaluations);
    }

    private record CumulDe(UUID evalueId, long nombre, long sommeNotes) implements CumulNotesParEvalue {
        @Override
        public UUID getEvalueId() {
            return evalueId;
        }

        @Override
        public long getNombre() {
            return nombre;
        }

        @Override
        public long getSommeNotes() {
            return sommeNotes;
        }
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

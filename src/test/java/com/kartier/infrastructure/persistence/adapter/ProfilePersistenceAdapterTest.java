package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.Evaluation;
import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import com.kartier.infrastructure.persistence.entity.UserEntity;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapper;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import com.kartier.infrastructure.persistence.repository.QuartierJpaRepository;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Lecture des évaluations du profil : seules celles révélées à l'instant donné (#7), filtrées par la requête. */
@ExtendWith(MockitoExtension.class)
class ProfilePersistenceAdapterTest {

    private static final UUID EVALUE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID EVALUATEUR = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final LocalDateTime INSTANT = LocalDateTime.of(2026, 12, 21, 8, 0);

    @Mock
    private ServiceOffertJpaRepository serviceRepo;

    @Mock
    private EvaluationJpaRepository evaluationRepo;

    @Mock
    private QuartierJpaRepository quartierRepo;

    @Mock
    private UserJpaRepository userRepo;

    @Mock
    private UserPersistenceMapper userMapper;

    @InjectMocks
    private ProfilePersistenceAdapter adapter;

    @Test
    @DisplayName("évaluations du profil : la requête des évaluations révélées à l'instant donné, chaque champ relu avec le nom de l'évaluateur")
    void evaluationsRevelees() {
        EvaluationEntity entite = EvaluationEntity.builder()
            .id(UUID.fromString("eeeeeeee-0000-0000-0000-000000000001"))
            .demandeId(UUID.fromString("dddddddd-0000-0000-0000-000000000004"))
            .evaluateurId(EVALUATEUR)
            .evalueId(EVALUE)
            .note((short) 5)
            .commentaire("Parfait")
            .createdAt(INSTANT.minusDays(2))
            .revealedAt(INSTANT.minusDays(1))
            .build();
        when(evaluationRepo.findReveleesRecues(EVALUE, INSTANT)).thenReturn(List.of(entite));
        when(userRepo.findById(EVALUATEUR)).thenReturn(Optional.of(UserEntity.builder().id(EVALUATEUR).nom("Awa Cliente").build()));

        List<Evaluation> evaluations = adapter.findEvaluationsReveleesByEvalue(EVALUE, INSTANT);

        assertThat(evaluations).singleElement().usingRecursiveComparison().isEqualTo(Evaluation.builder()
            .id(entite.getId())
            .demandeId(entite.getDemandeId())
            .evaluateurId(EVALUATEUR)
            .evaluateurNom("Awa Cliente")
            .evalueId(EVALUE)
            .note(5)
            .commentaire("Parfait")
            .createdAt(INSTANT.minusDays(2))
            .revealedAt(INSTANT.minusDays(1))
            .build());
        verify(evaluationRepo).findReveleesRecues(EVALUE, INSTANT);
        verifyNoMoreInteractions(evaluationRepo);
    }

    @Test
    @DisplayName("note moyenne du profil : celle des seules évaluations révélées à l'instant donné")
    void moyenneRevelee() {
        when(evaluationRepo.noteMoyenneRevelee(EVALUE, INSTANT)).thenReturn(3.5);

        assertThat(adapter.findNoteMoyenneRevelee(EVALUE, INSTANT)).isEqualTo(3.5);

        verify(evaluationRepo).noteMoyenneRevelee(EVALUE, INSTANT);
        verifyNoMoreInteractions(evaluationRepo);
    }

    @Test
    @DisplayName("nombre d'évaluations du profil : celui des seules évaluations révélées à l'instant donné")
    void nombreRevelees() {
        when(evaluationRepo.compterReveleesRecues(EVALUE, INSTANT)).thenReturn(2L);

        assertThat(adapter.countEvaluationsRevelees(EVALUE, INSTANT)).isEqualTo(2L);

        verify(evaluationRepo).compterReveleesRecues(EVALUE, INSTANT);
        verifyNoMoreInteractions(evaluationRepo);
    }
}

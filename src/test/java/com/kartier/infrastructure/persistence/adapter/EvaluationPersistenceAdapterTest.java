package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.model.Evaluation;
import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvaluationPersistenceAdapterTest {

    private static final UUID ID = UUID.fromString("eeeeeeee-0000-0000-0000-000000000001");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final LocalDateTime SOUMISE = LocalDateTime.of(2026, 12, 21, 8, 0);
    private static final LocalDateTime REVELATION = LocalDateTime.of(2026, 12, 23, 10, 0);

    @Mock
    private EvaluationJpaRepository evaluations;

    @InjectMocks
    private EvaluationPersistenceAdapter adapter;

    @Test
    @DisplayName("enregistrer : chaque champ est écrit, dont les dates venues de l'horloge ; l'insertion part aussitôt (saveAndFlush)")
    void enregistrer() {
        when(evaluations.saveAndFlush(any())).thenAnswer(appel -> {
            EvaluationEntity entite = appel.getArgument(0);
            entite.setId(ID);
            return entite;
        });

        Evaluation enregistree = adapter.enregistrer(nouvelle());

        ArgumentCaptor<EvaluationEntity> ecrite = ArgumentCaptor.forClass(EvaluationEntity.class);
        verify(evaluations).saveAndFlush(ecrite.capture());
        verifyNoMoreInteractions(evaluations);
        EvaluationEntity entite = ecrite.getValue();
        assertThat(entite.getDemandeId()).isEqualTo(DEMANDE);
        assertThat(entite.getEvaluateurId()).isEqualTo(CLIENT);
        assertThat(entite.getEvalueId()).isEqualTo(PRESTATAIRE);
        assertThat(entite.getNote()).isEqualTo((short) 4);
        assertThat(entite.getCommentaire()).isEqualTo("Travail soigné");
        assertThat(entite.getCreatedAt()).isEqualTo(SOUMISE);
        assertThat(entite.getRevealedAt()).isEqualTo(REVELATION);

        assertThat(enregistree).usingRecursiveComparison().isEqualTo(nouvelle().toBuilder().id(ID).build());
    }

    @Test
    @DisplayName("enregistrer : violation de l'unicité (demande, évaluateur) traduite en « déjà soumise » (409), pas en erreur 500")
    void unicite() {
        when(evaluations.saveAndFlush(any())).thenThrow(violation("uk_evaluations_demande_evaluateur"));

        assertThatThrownBy(() -> adapter.enregistrer(nouvelle()))
            .isInstanceOfSatisfying(ConflitEvaluationException.class, e -> assertThat(e.getMotif()).isEqualTo(Motif.DEJA_SOUMISE));
    }

    @Test
    @DisplayName("enregistrer : toute autre violation d'intégrité est propagée telle quelle")
    void autreViolation() {
        DataIntegrityViolationException autre = violation("evaluations_note_check");
        when(evaluations.saveAndFlush(any())).thenThrow(autre);

        assertThatThrownBy(() -> adapter.enregistrer(nouvelle())).isSameAs(autre);
    }

    @Test
    @DisplayName("reveler : une mise à jour ciblée de la date de révélation de cette évaluation")
    void reveler() {
        when(evaluations.reveler(ID, REVELATION)).thenReturn(1);

        adapter.reveler(ID, REVELATION);

        verify(evaluations).reveler(ID, REVELATION);
        verifyNoMoreInteractions(evaluations);
    }

    @Test
    @DisplayName("reveler une évaluation absente : erreur, pas de succès silencieux")
    void revelerAbsente() {
        when(evaluations.reveler(ID, REVELATION)).thenReturn(0);

        assertThatThrownBy(() -> adapter.reveler(ID, REVELATION))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(ID.toString());
    }

    @Test
    @DisplayName("findByDemandeId : les évaluations de la demande, chaque champ relu, dont la date de révélation")
    void findByDemandeId() {
        EvaluationEntity entite = EvaluationEntity.builder()
            .id(ID)
            .demandeId(DEMANDE)
            .evaluateurId(CLIENT)
            .evalueId(PRESTATAIRE)
            .note((short) 4)
            .commentaire("Travail soigné")
            .createdAt(SOUMISE)
            .revealedAt(REVELATION)
            .build();
        when(evaluations.findByDemandeId(DEMANDE)).thenReturn(List.of(entite));

        assertThat(adapter.findByDemandeId(DEMANDE)).singleElement()
            .usingRecursiveComparison().isEqualTo(nouvelle().toBuilder().id(ID).build());
    }

    private static Evaluation nouvelle() {
        return Evaluation.builder()
            .demandeId(DEMANDE)
            .evaluateurId(CLIENT)
            .evalueId(PRESTATAIRE)
            .note(4)
            .commentaire("Travail soigné")
            .createdAt(SOUMISE)
            .revealedAt(REVELATION)
            .build();
    }

    private static DataIntegrityViolationException violation(String contrainte) {
        return new DataIntegrityViolationException("violation",
            new ConstraintViolationException("violation de " + contrainte, new SQLException("23505"), contrainte));
    }
}

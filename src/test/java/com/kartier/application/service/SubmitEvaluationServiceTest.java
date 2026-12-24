package com.kartier.application.service;

import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.SubmitEvaluationUseCase.Command;
import com.kartier.domain.model.Evaluation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Non figés volontairement : les règles métier encore absentes (demande terminée, évaluation
 * de soi-même, doublons…) suivies par #25. Ici : la borne de la note et l'enregistrement.
 */
class SubmitEvaluationServiceTest {

    private static final UUID EVALUATEUR = UUID.randomUUID();
    private static final UUID EVALUE = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();

    private InMemoryProfileStore profils;
    private InMemoryUserStore users;
    private SubmitEvaluationService service;

    @BeforeEach
    void setUp() {
        profils = new InMemoryProfileStore();
        users = new InMemoryUserStore();
        service = new SubmitEvaluationService(profils, users);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5})
    @DisplayName("note dans les bornes : l'évaluation est enregistrée avec le nom de l'évaluateur")
    void enregistreLEvaluation(int note) {
        users.existe(Utilisateurs.client(EVALUATEUR));

        Evaluation enregistree = service.execute(new Command(EVALUATEUR, EVALUE, DEMANDE, note, "Travail soigné"));

        assertThat(profils.enregistrees()).singleElement().isSameAs(enregistree);
        assertThat(enregistree.getEvaluateurId()).isEqualTo(EVALUATEUR);
        assertThat(enregistree.getEvaluateurNom()).isEqualTo("Awa Cliente");
        assertThat(enregistree.getEvalueId()).isEqualTo(EVALUE);
        assertThat(enregistree.getDemandeId()).isEqualTo(DEMANDE);
        assertThat(enregistree.getNote()).isEqualTo(note);
        assertThat(enregistree.getCommentaire()).isEqualTo("Travail soigné");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6, -1})
    @DisplayName("note hors de 1 à 5 : refusée, rien n'est enregistré")
    void noteHorsBornes(int note) {
        assertThatThrownBy(() -> service.execute(new Command(EVALUATEUR, EVALUE, DEMANDE, note, "x")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("entre 1 et 5");
        assertThat(profils.enregistrees()).isEmpty();
    }

    @Test
    @DisplayName("évaluateur introuvable : nommé « Inconnu »")
    void evaluateurInconnu() {
        Evaluation enregistree = service.execute(new Command(EVALUATEUR, EVALUE, DEMANDE, 3, null));

        assertThat(enregistree.getEvaluateurNom()).isEqualTo("Inconnu");
    }
}

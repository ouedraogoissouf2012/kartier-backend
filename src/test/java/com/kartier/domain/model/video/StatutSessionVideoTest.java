package com.kartier.domain.model.video;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** États d'une session de consultation vidéo (#40) : proposée → en cours → terminée, ou refusée. */
class StatutSessionVideoTest {

    @ParameterizedTest
    @EnumSource(StatutSessionVideo.class)
    @DisplayName("chaque statut a un libellé non vide, affichable dans un message")
    void chaqueStatutAUnLibelle(StatutSessionVideo statut) {
        assertThat(statut.libelle()).isNotBlank();
    }

    @Test
    @DisplayName("seule une session proposée se rejoint ou se refuse")
    void statutsQuiAttendentUneReponse() {
        assertThat(StatutSessionVideo.PROPOSEE.attendUneReponse()).isTrue();
        assertThat(StatutSessionVideo.EN_COURS.attendUneReponse()).isFalse();
        assertThat(StatutSessionVideo.TERMINEE.attendUneReponse()).isFalse();
        assertThat(StatutSessionVideo.REFUSEE.attendUneReponse()).isFalse();
    }

    @Test
    @DisplayName("les signaux ne circulent que sur une session ouverte : proposée ou en cours")
    void statutsQuiLaissentCirculerLesSignaux() {
        assertThat(StatutSessionVideo.PROPOSEE.laisseCirculerLesSignaux()).isTrue();
        assertThat(StatutSessionVideo.EN_COURS.laisseCirculerLesSignaux()).isTrue();
        assertThat(StatutSessionVideo.TERMINEE.laisseCirculerLesSignaux()).isFalse();
        assertThat(StatutSessionVideo.REFUSEE.laisseCirculerLesSignaux()).isFalse();
    }

    @Test
    @DisplayName("une session close ne change plus d'état")
    void statutsClos() {
        assertThat(StatutSessionVideo.TERMINEE.estClos()).isTrue();
        assertThat(StatutSessionVideo.REFUSEE.estClos()).isTrue();
        assertThat(StatutSessionVideo.PROPOSEE.estClos()).isFalse();
        assertThat(StatutSessionVideo.EN_COURS.estClos()).isFalse();
    }

    /**
     * Une session close ne laisse plus rien circuler, et une session qui laisse circuler n'est pas close : les deux
     * notions doivent rester opposées, sinon un état ajouté plus tard pourrait relayer des signaux après la fin.
     */
    @Test
    @DisplayName("« clos » et « laisse circuler » sont exactement opposés, pour tout état")
    void closEtCirculationSontOpposes() {
        for (StatutSessionVideo statut : StatutSessionVideo.values()) {
            assertThat(statut.laisseCirculerLesSignaux()).as("%s", statut).isNotEqualTo(statut.estClos());
        }
    }
}

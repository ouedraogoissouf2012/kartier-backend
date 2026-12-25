package com.kartier.bootstrap.planification;

import com.kartier.application.port.in.TransmettreReglementUseCase.Issue;
import com.kartier.application.port.in.TransmettreReglementUseCase.Resultat;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.sequestre.Sequestre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Déclencheurs planifiés du séquestre (#5) : chaque séquestre listé est traité une fois, une erreur sur l'un n'empêche
 * pas les suivants, la transmission s'arrête au premier « indisponible ». Leur enregistrement dans l'application réelle
 * est vérifié par {@code SequestresParcoursIT}.
 */
class PlanificationSequestresTest {

    private final UUID libere = UUID.randomUUID();
    private final UUID rienAFaire = UUID.randomUUID();
    private final UUID modifieEntreTemps = UUID.randomUUID();
    private final UUID enErreur = UUID.randomUUID();
    private final UUID dernier = UUID.randomUUID();
    private final List<UUID> traites = new ArrayList<>();

    @Test
    @DisplayName("régularisation : chaque séquestre listé une fois, dans l'ordre, malgré un conflit ou une erreur")
    void regulariser() {
        PlanificationSequestres planification = new PlanificationSequestres(
            () -> List.of(libere, modifieEntreTemps, enErreur, rienAFaire, dernier),
            id -> {
                traites.add(id);
                if (id.equals(modifieEntreTemps)) {
                    throw new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "une autre instance est passée");
                }
                if (id.equals(enErreur)) {
                    throw new IllegalStateException("données incohérentes");
                }
                return id.equals(rienAFaire) ? Optional.empty() : Optional.of(Sequestre.builder().id(id).build());
            },
            List::of,
            id -> { throw new AssertionError("aucune transmission attendue"); });

        planification.regulariser();

        assertThat(traites).containsExactly(libere, modifieEntreTemps, enErreur, rienAFaire, dernier);
    }

    @Test
    @DisplayName("transmission : continue après un ordre déjà transmis, un conflit ou une erreur ; s'arrête au premier « indisponible »")
    void transmettre() {
        UUID indisponible = UUID.randomUUID();
        Map<UUID, Resultat> resultats = Map.of(
            libere, new Resultat(Issue.TRANSMIS, "FLW-1"),
            rienAFaire, new Resultat(Issue.DEJA_TRANSMIS, "FLW-0"),
            indisponible, new Resultat(Issue.INDISPONIBLE, "aucun prestataire de paiement"));
        PlanificationSequestres planification = new PlanificationSequestres(
            List::of,
            id -> { throw new AssertionError("aucune régularisation attendue"); },
            () -> List.of(libere, rienAFaire, modifieEntreTemps, enErreur, indisponible, dernier),
            id -> {
                traites.add(id);
                if (id.equals(modifieEntreTemps)) {
                    throw new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "une autre instance est passée");
                }
                if (id.equals(enErreur)) {
                    throw new IllegalStateException("ordre invalide");
                }
                return resultats.get(id);
            });

        planification.transmettreReglements();

        assertThat(traites).containsExactly(libere, rienAFaire, modifieEntreTemps, enErreur, indisponible);
    }

    @Test
    @DisplayName("intervalle et délai initial viennent de la configuration (kartier.sequestre.*), sans valeur codée en dur")
    void configurable() throws NoSuchMethodException {
        for (String tache : List.of("regulariser", "transmettreReglements")) {
            Scheduled planifie = PlanificationSequestres.class.getMethod(tache).getAnnotation(Scheduled.class);

            assertThat(planifie).as(tache).isNotNull();
            assertThat(planifie.fixedDelayString()).isEqualTo("${kartier.sequestre.intervalle}");
            assertThat(planifie.initialDelayString()).isEqualTo("${kartier.sequestre.delai-initial}");
        }
    }
}

package com.kartier.application.port.out;

import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Lectures du profil public d'un utilisateur. Les évaluations reçues n'y figurent qu'une fois révélées (#7) : une
 * note encore cachée ne compte ni dans la liste, ni dans la moyenne, ni dans le nombre d'évaluations.
 */
public interface ProfilePort {
    List<ServiceOffert> findServicesByPrestataire(UUID prestataireId);

    /** Évaluations reçues par {@code evalueId} et révélées à {@code instant}, de la plus récente à la plus ancienne. */
    List<Evaluation> findEvaluationsReveleesByEvalue(UUID evalueId, LocalDateTime instant);

    /** Moyenne des notes reçues et révélées à {@code instant} ; {@code null} s'il n'y en a aucune. */
    Double findNoteMoyenneRevelee(UUID evalueId, LocalDateTime instant);

    /** Nombre d'évaluations reçues et révélées à {@code instant}. */
    long countEvaluationsRevelees(UUID evalueId, LocalDateTime instant);

    String findQuartierNom(UUID quartierId);
}

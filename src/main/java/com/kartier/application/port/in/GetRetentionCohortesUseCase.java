package com.kartier.application.port.in;

import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.exception.PlageCohortesInvalideException;
import com.kartier.domain.model.cohorte.RetentionCohortes;

import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

/**
 * Rétention des cohortes mensuelles d'inscrits à J+30, J+60 et J+90 (#17), réservée aux administrateurs actifs. Le calcul
 * d'une plage est servi depuis un cache en mémoire pendant sa durée de vie (une heure par défaut) ; la rétention renvoyée
 * dit quand elle a été calculée et jusqu'à quand elle est servie (ADR 0006).
 */
public interface GetRetentionCohortesUseCase {

    /**
     * @param adminId l'administrateur authentifié (celui du jeton, vérifié à nouveau en base)
     * @param depuis  premier mois d'inscription ; {@code null} : les 12 mois qui finissent à {@code jusqua}
     * @param jusqua  dernier mois d'inscription ; {@code null} : le mois en cours
     */
    record Query(UUID adminId, YearMonth depuis, YearMonth jusqua) {
        public Query {
            Objects.requireNonNull(adminId, "adminId");
        }
    }

    /**
     * @throws AccesAnalyticsRefuseException  si le compte n'est pas un administrateur actif (contrôlé en premier)
     * @throws PlageCohortesInvalideException si la plage est refusée (après le mois en cours, plus de 24 mois, à l'envers,
     *                                        avant 2000)
     */
    RetentionCohortes execute(Query query);
}

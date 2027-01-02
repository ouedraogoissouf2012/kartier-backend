package com.kartier.domain.model.certification;

import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Les données d'un prestataire dont son éligibilité au badge est tirée (#38). Un seul endroit décide quelle source
 * alimente quel critère, comme {@code DonneesTrustScore} le fait pour le Trust Score : la lecture du prestataire
 * ({@code GET /prestataires/certification}) et le dépôt d'une demande évaluent donc la même chose.
 *
 * @param kycValide   la pièce d'identité est validée (#8) ; {@code false} si rien n'a été soumis, si l'examen est en
 *                    cours ou si elle a été refusée
 * @param inscritLe   date de création du compte, d'où se compte l'ancienneté
 * @param evaluations évaluations reçues et déjà révélées (#7) : une note encore cachée par le double aveugle n'entre
 *                    ni dans le compte ni dans la moyenne
 */
public record DonneesEligibilite(boolean kycValide, LocalDateTime inscritLe, StatistiquesEvaluations evaluations) {

    public DonneesEligibilite {
        Objects.requireNonNull(inscritLe, "inscritLe");
        Objects.requireNonNull(evaluations, "evaluations");
    }

    /**
     * Les données assemblées à partir des sources du prestataire. « KYC validé » se traduit ici, une seule fois :
     * seul {@code APPROVED} compte, un dossier en cours d'examen ou refusé ne vaut pas validation.
     *
     * @param statutKyc   statut du dossier d'identité (#8)
     * @param inscritLe   date de création du compte
     * @param evaluations évaluations reçues et révélées (#7)
     */
    public static DonneesEligibilite de(StatutKyc statutKyc, LocalDateTime inscritLe,
                                        StatistiquesEvaluations evaluations) {
        return new DonneesEligibilite(Objects.requireNonNull(statutKyc, "statutKyc") == StatutKyc.APPROVED,
            inscritLe, evaluations);
    }
}

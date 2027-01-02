package com.kartier.web.dto.response;

import com.kartier.domain.model.certification.CritereCertification;
import com.kartier.domain.model.certification.SituationCertification;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * Ce qu'un prestataire lit de son badge (#38) : son dossier, et critère par critère ce qui est acquis et ce qui
 * manque. Chaque critère est rendu avec son libellé : le client affiche la liste sans la rédiger, et un seuil modifié
 * côté serveur n'y laisse pas un texte périmé.
 *
 * @param certification              dossier du prestataire
 * @param criteres                   tous les critères, chacun avec son libellé et son état
 * @param peutDemander               une demande est recevable maintenant
 * @param prochaineDemandePossibleLe après un refus, la date à partir de laquelle redemander ; {@code null} sinon
 */
public record SituationCertificationResponse(
    CertificationResponse certification,
    List<CritereItem> criteres,
    boolean peutDemander,
    LocalDateTime prochaineDemandePossibleLe
) {
    /**
     * @param critere code stable du critère
     * @param libelle texte affichable, qui cite son propre seuil
     * @param rempli  le prestataire remplit ce critère
     */
    public record CritereItem(CritereCertification critere, String libelle, boolean rempli) {}

    public static SituationCertificationResponse from(SituationCertification situation) {
        List<CritereItem> criteres = Arrays.stream(CritereCertification.values())
            .map(critere -> new CritereItem(critere, critere.libelle(), situation.eligibilite().remplit(critere)))
            .toList();
        return new SituationCertificationResponse(
            CertificationResponse.from(situation.certification()),
            criteres,
            situation.peutDemander(),
            situation.certification().prochaineDemandePossibleLe().orElse(null));
    }
}

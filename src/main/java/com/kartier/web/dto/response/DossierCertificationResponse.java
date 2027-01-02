package com.kartier.web.dto.response;

import com.kartier.domain.model.certification.DossierCertification;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Ce qu'un administrateur lit d'un dossier de badge (#38) : son état courant et l'historique complet des actions, de
 * la plus ancienne à la plus récente. C'est le critère « historique des décisions admin » de l'issue.
 *
 * @param certification état courant du dossier
 * @param historique    actions survenues, de la plus ancienne à la plus récente
 */
public record DossierCertificationResponse(CertificationResponse certification, List<EvenementItem> historique) {

    /**
     * @param statut    état atteint par cette action
     * @param auteurId  le prestataire lui-même pour une demande, l'administrateur pour une prise en revue ou une décision
     * @param motif     motif du refus, ou {@code null}
     * @param survenuLe instant de l'action
     */
    public record EvenementItem(StatutCertification statut, UUID auteurId, String motif, LocalDateTime survenuLe) {

        static EvenementItem from(EvenementCertification e) {
            return new EvenementItem(e.statut(), e.auteurId(), e.motif(), e.survenuLe());
        }
    }

    public static DossierCertificationResponse from(DossierCertification dossier) {
        return new DossierCertificationResponse(CertificationResponse.from(dossier.certification()),
            dossier.historique().stream().map(EvenementItem::from).toList());
    }
}

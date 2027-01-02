package com.kartier.web.dto.response;

import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Un dossier de badge « Artisan Certifié Kartier » (#38). {@code certifie} est redondant avec {@code statut} et c'est
 * volontaire : un client qui affiche le badge n'a pas à connaître la liste des statuts pour savoir s'il doit le
 * montrer.
 *
 * @param prestataireId     prestataire du dossier
 * @param statut            état du dossier
 * @param certifie          le prestataire porte le badge
 * @param demandeeLe        date de la demande en cours, ou de la dernière
 * @param priseEnRevueLe    date de la prise en revue, ou {@code null}
 * @param priseEnRevuePar   administrateur qui a pris le dossier en revue, ou {@code null}
 * @param decideeLe         date de la décision, ou {@code null}
 * @param decideePar        administrateur qui a décidé, ou {@code null}
 * @param motifRefus        motif du refus, ou {@code null}
 */
public record CertificationResponse(
    UUID prestataireId,
    StatutCertification statut,
    boolean certifie,
    LocalDateTime demandeeLe,
    LocalDateTime priseEnRevueLe,
    UUID priseEnRevuePar,
    LocalDateTime decideeLe,
    UUID decideePar,
    String motifRefus
) {
    public static CertificationResponse from(Certification c) {
        return new CertificationResponse(c.getPrestataireId(), c.getStatut(), c.porteLeBadge(), c.getDemandeeLe(),
            c.getPriseEnRevueLe(), c.getPriseEnRevuePar(), c.getDecideeLe(), c.getDecideePar(), c.getMotifRefus());
    }
}

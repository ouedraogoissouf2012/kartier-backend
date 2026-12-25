package com.kartier.infrastructure.journal;

import com.kartier.application.port.out.JournalAccesKycPort;
import com.kartier.domain.model.kyc.StatutKyc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Journal d'audit KYC (#8) sur un journal dédié, {@code com.kartier.audit.kyc}, que l'exploitant peut diriger vers
 * un support à part et conserver plus longtemps. Format clé=valeur, une ligne par événement, identifiants
 * techniques seulement.
 */
@Component
public class JournalAccesKycAdapter implements JournalAccesKycPort {

    private static final Logger AUDIT = LoggerFactory.getLogger("com.kartier.audit.kyc");

    @Override
    public void documentConsulte(UUID adminId, UUID prestataireId) {
        AUDIT.info("kyc.document.consulte admin={} prestataire={}", adminId, prestataireId);
    }

    @Override
    public void decisionPrise(UUID adminId, UUID prestataireId, StatutKyc decision) {
        AUDIT.info("kyc.decision admin={} prestataire={} decision={}", adminId, prestataireId, decision);
    }
}

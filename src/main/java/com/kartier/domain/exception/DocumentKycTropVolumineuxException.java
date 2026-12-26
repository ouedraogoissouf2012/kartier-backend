package com.kartier.domain.exception;

import com.kartier.domain.model.kyc.DocumentKyc;

/** Pièce d'identité au-delà de {@link DocumentKyc#TAILLE_MAX_OCTETS} (#8), traduite en 413. */
public class DocumentKycTropVolumineuxException extends DocumentKycInvalideException {

    public DocumentKycTropVolumineuxException() {
        super(CodeRefus.DOCUMENT_KYC_TROP_VOLUMINEUX, "Le document dépasse la taille maximale de " + DocumentKyc.TAILLE_MAX_OCTETS / (1024 * 1024) + " Mo");
    }
}

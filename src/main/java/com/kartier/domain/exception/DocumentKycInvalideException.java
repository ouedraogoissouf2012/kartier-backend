package com.kartier.domain.exception;

/**
 * Pièce d'identité refusée par le domaine (#8), traduite en 400 : contenu vide, ou format réel qui n'est ni JPEG,
 * ni PNG, ni PDF. Une pièce trop volumineuse est un cas particulier ({@link DocumentKycTropVolumineuxException}, 413).
 */
public class DocumentKycInvalideException extends SaisieInvalideException {

    protected DocumentKycInvalideException(String message) {
        this(CodeRefus.DOCUMENT_KYC_INVALIDE, message);
    }

    protected DocumentKycInvalideException(CodeRefus code, String message) {
        super(code, message);
    }

    public static DocumentKycInvalideException vide() {
        return new DocumentKycInvalideException("Le document est vide");
    }

    public static DocumentKycInvalideException formatNonAccepte() {
        return new DocumentKycInvalideException(
            "Format non accepté : la pièce d'identité doit être une image JPEG ou PNG, ou un PDF");
    }
}

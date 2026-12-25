package com.kartier.domain.model.kyc;

import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;

import java.util.Objects;

/**
 * Une pièce d'identité : son contenu et son format réel (#8). Instance immuable : le contenu est copié à l'entrée
 * et à la sortie.
 */
public final class DocumentKyc {

    /**
     * 5 Mio : une photo de téléphone ou un scan de carte tient largement en dessous. Même valeur que
     * {@code spring.servlet.multipart.max-file-size} ({@code LimitesMultipartTest} échoue si elles divergent).
     */
    public static final long TAILLE_MAX_OCTETS = 5L * 1024 * 1024;

    private final byte[] contenu;
    private final TypeDocumentKyc type;

    private DocumentKyc(byte[] contenu, TypeDocumentKyc type) {
        this.contenu = contenu;
        this.type = type;
    }

    /**
     * Pièce envoyée par un prestataire. Contrôles dans cet ordre : non vide, au plus {@link #TAILLE_MAX_OCTETS},
     * format réel reconnu ({@link TypeDocumentKyc#detecter}).
     *
     * @throws DocumentKycInvalideException        si le contenu est vide ou d'un format non accepté
     * @throws DocumentKycTropVolumineuxException si le contenu dépasse la taille maximale
     */
    public static DocumentKyc depuis(byte[] contenu) {
        if (contenu == null || contenu.length == 0) {
            throw DocumentKycInvalideException.vide();
        }
        if (contenu.length > TAILLE_MAX_OCTETS) {
            throw new DocumentKycTropVolumineuxException();
        }
        TypeDocumentKyc type = TypeDocumentKyc.detecter(contenu)
            .orElseThrow(DocumentKycInvalideException::formatNonAccepte);
        return new DocumentKyc(contenu.clone(), type);
    }

    /**
     * Pièce relue depuis le stockage, avec le format enregistré à sa soumission. Aucun contrôle : une règle plus
     * stricte adoptée plus tard ne doit pas rendre illisible une pièce déjà soumise.
     */
    public static DocumentKyc relu(byte[] contenu, TypeDocumentKyc type) {
        return new DocumentKyc(Objects.requireNonNull(contenu, "contenu").clone(), Objects.requireNonNull(type, "type"));
    }

    public byte[] contenu() {
        return contenu.clone();
    }

    public TypeDocumentKyc type() {
        return type;
    }

    public int taille() {
        return contenu.length;
    }
}

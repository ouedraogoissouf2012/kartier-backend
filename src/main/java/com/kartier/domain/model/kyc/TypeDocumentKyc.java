package com.kartier.domain.model.kyc;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * Formats acceptés pour une pièce d'identité (#8), reconnus à leurs octets magiques. Le nom du fichier et le
 * {@code Content-Type} annoncé par le client ne sont jamais consultés : un exécutable renommé en {@code .jpg} reste
 * un exécutable, et il est refusé.
 *
 * <p>Signatures exigées dès le premier octet :
 * <ul>
 *   <li>JPEG : {@code FF D8 FF} (marqueur SOI suivi d'un marqueur de segment) ;</li>
 *   <li>PNG : les 8 octets {@code 89 50 4E 47 0D 0A 1A 0A} ;</li>
 *   <li>PDF : {@code %PDF-}. La norme tolère un en-tête jusqu'au 1024e octet ; il est exigé ici en tête, ce que
 *       produisent les applications de numérisation et d'export.</li>
 * </ul>
 * Pas de GIF, de SVG (qui peut porter du script), ni de format bureautique : une photo ou un scan suffit.
 */
public enum TypeDocumentKyc {
    JPEG("image/jpeg", "jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("image/png", "png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}),
    PDF("application/pdf", "pdf", "%PDF-".getBytes(StandardCharsets.US_ASCII));

    private final String typeMime;
    private final String extension;
    private final byte[] signature;

    TypeDocumentKyc(String typeMime, String extension, byte[] signature) {
        this.typeMime = typeMime;
        this.extension = extension;
        this.signature = signature;
    }

    /** Le format dont le contenu porte la signature, ou rien si aucun format accepté ne correspond. */
    public static Optional<TypeDocumentKyc> detecter(byte[] contenu) {
        if (contenu == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(type -> type.commencePar(contenu)).findFirst();
    }

    /** Type MIME du format réel, à annoncer quand le document est renvoyé. */
    public String typeMime() {
        return typeMime;
    }

    /** Extension du format réel, sans point. */
    public String extension() {
        return extension;
    }

    private boolean commencePar(byte[] contenu) {
        return contenu.length >= signature.length
            && Arrays.equals(contenu, 0, signature.length, signature, 0, signature.length);
    }
}

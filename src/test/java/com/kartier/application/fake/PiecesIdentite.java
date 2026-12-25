package com.kartier.application.fake;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Contenus de test générés à la volée : rien n'est versionné, et aucun ne contient de donnée personnelle. Seuls les
 * premiers octets comptent pour la détection du format ; le reste est un remplissage reconnaissable.
 */
public final class PiecesIdentite {

    private static final byte[] SIGNATURE_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    private static final byte[] SIGNATURE_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] SIGNATURE_PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SIGNATURE_EXE = {'M', 'Z', (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00};

    private PiecesIdentite() {
    }

    public static byte[] jpeg() {
        return avecSignature(SIGNATURE_JPEG, 2_048, (byte) 'j');
    }

    public static byte[] png() {
        return png(1_024);
    }

    public static byte[] png(int taille) {
        return avecSignature(SIGNATURE_PNG, taille, (byte) 'p');
    }

    public static byte[] pdf() {
        return avecSignature(SIGNATURE_PDF, 3_072, (byte) 'd');
    }

    /** Un exécutable Windows (en-tête « MZ ») : ce qu'on enverrait en le renommant {@code cni.jpg}. */
    public static byte[] executable() {
        return avecSignature(SIGNATURE_EXE, 512, (byte) 0);
    }

    private static byte[] avecSignature(byte[] signature, int taille, byte remplissage) {
        byte[] contenu = new byte[taille];
        Arrays.fill(contenu, remplissage);
        System.arraycopy(signature, 0, contenu, 0, signature.length);
        return contenu;
    }
}

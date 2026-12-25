package com.kartier.domain.model.audio;

import java.nio.charset.StandardCharsets;

/**
 * Lecture bornée d'entiers dans un fichier reçu. Les positions sont des {@code long} : elles se calculent à partir de
 * tailles lues dans le fichier lui-même, qu'on ne laisse jamais déborder. Toute lecture hors du fichier lève
 * {@link AudioIllisible} au lieu d'une {@code ArrayIndexOutOfBoundsException}.
 */
final class Octets {

    private Octets() {
    }

    static int u8(byte[] f, long pos) {
        exiger(f, pos, 1);
        return f[(int) pos] & 0xFF;
    }

    static int u16be(byte[] f, long pos) {
        exiger(f, pos, 2);
        return (u8(f, pos) << 8) | u8(f, pos + 1);
    }

    static int u16le(byte[] f, long pos) {
        exiger(f, pos, 2);
        return u8(f, pos) | (u8(f, pos + 1) << 8);
    }

    static long u32be(byte[] f, long pos) {
        exiger(f, pos, 4);
        return ((long) u16be(f, pos) << 16) | u16be(f, pos + 2);
    }

    static long u32le(byte[] f, long pos) {
        exiger(f, pos, 4);
        return u16le(f, pos) | ((long) u16le(f, pos + 2) << 16);
    }

    /** Entier non signé sur 64 bits ; au-delà de 2^63 - 1, la valeur lue est négative : à l'appelant de la traiter. */
    static long u64be(byte[] f, long pos) {
        exiger(f, pos, 8);
        return (u32be(f, pos) << 32) | u32be(f, pos + 4);
    }

    /** Vrai si {@code f} contient {@code signature} (ASCII) à {@code pos} ; faux, sans erreur, s'il est trop court. */
    static boolean commencePar(byte[] f, long pos, String signature) {
        byte[] attendu = signature.getBytes(StandardCharsets.US_ASCII);
        if (f == null || pos < 0 || pos + attendu.length > f.length) {
            return false;
        }
        for (int i = 0; i < attendu.length; i++) {
            if (f[(int) pos + i] != attendu[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Quatre octets lus comme un identifiant (type de boîte, gestionnaire de piste), pour un message d'erreur : tout
     * caractère hors de l'ASCII imprimable est remplacé par « ? ».
     */
    static String identifiant(byte[] f, long pos) {
        exiger(f, pos, 4);
        StringBuilder texte = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            int octet = u8(f, pos + i);
            texte.append(octet >= 0x20 && octet < 0x7F ? (char) octet : '?');
        }
        return texte.toString();
    }

    private static void exiger(byte[] f, long pos, int longueur) {
        if (pos < 0 || pos > f.length - (long) longueur) {
            throw new AudioIllisible("fichier tronqué");
        }
    }
}

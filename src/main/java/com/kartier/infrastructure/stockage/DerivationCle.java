package com.kartier.infrastructure.stockage;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;

/**
 * HKDF-SHA256 (RFC 5869) : dérive d'une clé maîtresse des clés indépendantes, une par usage (le contexte {@code info}).
 * Connaître une clé dérivée ne révèle ni la clé maîtresse ni les autres clés dérivées.
 */
final class DerivationCle {

    private static final String HMAC = "HmacSHA256";
    private static final int TAILLE_HMAC = 32;

    private DerivationCle() {
    }

    /**
     * @param sel      sel facultatif ({@code null} ou vide : 32 octets nuls, comme le prévoit la RFC)
     * @param longueur 1 à 255 × 32 octets
     */
    static byte[] hkdfSha256(byte[] cleMaitresse, byte[] sel, byte[] info, int longueur) {
        if (longueur < 1 || longueur > 255 * TAILLE_HMAC) {
            throw new IllegalArgumentException("Longueur de clé dérivée hors de 1 à " + 255 * TAILLE_HMAC + " octets");
        }
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(sel == null || sel.length == 0 ? new byte[TAILLE_HMAC] : sel, HMAC));
            byte[] pseudoAleatoire = mac.doFinal(cleMaitresse);

            mac.init(new SecretKeySpec(pseudoAleatoire, HMAC));
            byte[] cle = new byte[longueur];
            byte[] bloc = new byte[0];
            int produits = 0;
            for (int compteur = 1; produits < longueur; compteur++) {
                mac.update(bloc);
                mac.update(info);
                mac.update((byte) compteur);
                bloc = mac.doFinal();
                int copies = Math.min(bloc.length, longueur - produits);
                System.arraycopy(bloc, 0, cle, produits, copies);
                produits += copies;
            }
            return cle;
        } catch (GeneralSecurityException indisponible) {
            // HMAC-SHA256 est exigé de toute JVM conforme : son absence est une panne de la plate-forme.
            throw new IllegalStateException("HMAC-SHA256 indisponible", indisponible);
        }
    }
}

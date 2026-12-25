package com.kartier.infrastructure.stockage;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Chiffrement au repos des fichiers privés — pièces d'identité (#8), messages vocaux (#12) : AES-256-GCM, chiffrement
 * authentifié (toute altération est détectée à la lecture).
 *
 * <p>Format d'un fichier : {@code [version : 1 octet = 1][IV : 12 octets][chiffré + étiquette de 16 octets]}.
 * <ul>
 *   <li>l'IV est tiré au hasard à chaque écriture : deux chiffrements du même contenu diffèrent ;</li>
 *   <li>les données associées sont la clé de stockage du fichier : un fichier recopié ou déplacé sous la clé d'un
 *       autre ne se déchiffre pas ;</li>
 *   <li>l'octet de version permettra une rotation de clé ou un changement d'algorithme sans ambiguïté.</li>
 * </ul>
 * Avec un IV aléatoire de 96 bits, une même clé reste sûre bien au-delà du volume attendu (limite usuelle : 2^32
 * chiffrements par clé).
 */
public final class ChiffrementDocument {

    static final int TAILLE_CLE_OCTETS = 32;
    private static final byte VERSION = 1;
    private static final int TAILLE_IV_OCTETS = 12;
    private static final int TAILLE_ETIQUETTE_BITS = 128;
    private static final int TAILLE_EN_TETE = 1 + TAILLE_IV_OCTETS;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final SecretKeySpec cle;
    private final SecureRandom aleatoire = new SecureRandom();

    public ChiffrementDocument(byte[] cle) {
        if (cle == null || cle.length != TAILLE_CLE_OCTETS) {
            throw new IllegalArgumentException("La clé de chiffrement des documents doit faire 256 bits");
        }
        this.cle = new SecretKeySpec(cle.clone(), "AES");
    }

    public byte[] chiffrer(byte[] clair, byte[] donneesAssociees) {
        byte[] iv = new byte[TAILLE_IV_OCTETS];
        aleatoire.nextBytes(iv);
        try {
            Cipher chiffreur = Cipher.getInstance(TRANSFORMATION);
            chiffreur.init(Cipher.ENCRYPT_MODE, cle, new GCMParameterSpec(TAILLE_ETIQUETTE_BITS, iv));
            chiffreur.updateAAD(donneesAssociees);
            byte[] chiffre = chiffreur.doFinal(clair);
            byte[] fichier = new byte[TAILLE_EN_TETE + chiffre.length];
            fichier[0] = VERSION;
            System.arraycopy(iv, 0, fichier, 1, TAILLE_IV_OCTETS);
            System.arraycopy(chiffre, 0, fichier, TAILLE_EN_TETE, chiffre.length);
            return fichier;
        } catch (GeneralSecurityException indisponible) {
            // AES-GCM est exigé de toute JVM conforme : son absence est une panne de la plate-forme.
            throw new IllegalStateException("Chiffrement AES-GCM indisponible", indisponible);
        }
    }

    /**
     * @throws DocumentIllisibleException si le fichier est tronqué, d'une version inconnue, altéré, chiffré avec une
     *                                    autre clé ou pour d'autres données associées
     */
    public byte[] dechiffrer(byte[] fichier, byte[] donneesAssociees) {
        if (fichier == null || fichier.length < TAILLE_EN_TETE + TAILLE_ETIQUETTE_BITS / 8) {
            throw new DocumentIllisibleException("Document chiffré tronqué");
        }
        if (fichier[0] != VERSION) {
            throw new DocumentIllisibleException("Document chiffré de version inconnue : " + fichier[0]);
        }
        try {
            Cipher dechiffreur = Cipher.getInstance(TRANSFORMATION);
            dechiffreur.init(Cipher.DECRYPT_MODE, cle,
                new GCMParameterSpec(TAILLE_ETIQUETTE_BITS, Arrays.copyOfRange(fichier, 1, TAILLE_EN_TETE)));
            dechiffreur.updateAAD(donneesAssociees);
            return dechiffreur.doFinal(fichier, TAILLE_EN_TETE, fichier.length - TAILLE_EN_TETE);
        } catch (AEADBadTagException integrite) {
            throw new DocumentIllisibleException("Intégrité du document non vérifiée (altéré, déplacé ou autre clé)", integrite);
        } catch (GeneralSecurityException indisponible) {
            throw new IllegalStateException("Chiffrement AES-GCM indisponible", indisponible);
        }
    }
}

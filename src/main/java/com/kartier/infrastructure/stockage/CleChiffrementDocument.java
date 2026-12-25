package com.kartier.infrastructure.stockage;

import java.util.Base64;

/**
 * Clé de chiffrement des pièces d'identité, lue au démarrage depuis {@code KARTIER_KYC_CLE_CHIFFREMENT} (#8) : 256
 * bits encodés en base64, sans valeur par défaut. Une clé absente, mal encodée ou de mauvaise taille refuse le
 * démarrage. Aucun message d'erreur ne contient la valeur reçue.
 *
 * <p>Perdre cette clé rend illisibles toutes les pièces déjà stockées : elle se sauvegarde à part des fichiers
 * (gestionnaire de secrets), jamais dans la même sauvegarde que le répertoire des pièces.
 */
public final class CleChiffrementDocument {

    private static final String GENERER = "générer une valeur avec « openssl rand -base64 32 »";

    private CleChiffrementDocument() {
    }

    public static byte[] depuis(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException(
                "KARTIER_KYC_CLE_CHIFFREMENT manquante : " + GENERER + " et la fournir en variable d'environnement");
        }
        byte[] octets;
        try {
            octets = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException illisible) {
            throw new IllegalStateException("KARTIER_KYC_CLE_CHIFFREMENT doit être encodée en base64 : " + GENERER);
        }
        if (octets.length != ChiffrementDocument.TAILLE_CLE_OCTETS) {
            throw new IllegalStateException("KARTIER_KYC_CLE_CHIFFREMENT doit faire exactement 256 bits (reçu : "
                + octets.length * 8 + " bits) ; " + GENERER);
        }
        return octets;
    }
}

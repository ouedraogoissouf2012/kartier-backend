package com.kartier.infrastructure.security;

import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.util.Set;

/**
 * Clé de signature des JWT (HS256), construite au démarrage depuis {@code JWT_SECRET} (#23).
 * Sans secret, avec un secret trop court, mal encodé ou déjà publié, l'application refuse de démarrer.
 * Aucun message d'erreur ne contient la valeur du secret.
 */
public final class CleJwt {

    /** HS256 exige une clé d'au moins 256 bits. */
    static final int OCTETS_MINIMUM = 32;

    /** Secrets publiés dans l'historique du dépôt : refusés même fournis explicitement. */
    private static final Set<String> SECRETS_COMPROMIS = Set.of(
        "a2FydGllci1zZWNyZXQta2V5LWNoYW5nZS1pbi1wcm9kdWN0aW9u");

    private static final String GENERER = "générer une valeur avec « openssl rand -base64 48 »";

    private CleJwt() {
    }

    public static SecretKey depuis(String secretBase64) {
        if (secretBase64 == null || secretBase64.isBlank()) {
            throw new IllegalStateException("JWT_SECRET manquant : " + GENERER + " et la fournir en variable d'environnement");
        }
        String secret = secretBase64.trim();
        if (SECRETS_COMPROMIS.contains(secret)) {
            throw new IllegalStateException("JWT_SECRET compromis (publié dans l'historique du dépôt) : " + GENERER);
        }
        byte[] octets;
        try {
            octets = Decoders.BASE64.decode(secret);
        } catch (RuntimeException illisible) {
            throw new IllegalStateException("JWT_SECRET doit être encodé en base64 : " + GENERER);
        }
        if (octets.length < OCTETS_MINIMUM) {
            throw new IllegalStateException("JWT_SECRET trop court : " + octets.length * 8
                + " bits, 256 minimum pour HS256 ; " + GENERER);
        }
        return Keys.hmacShaKeyFor(octets);
    }
}

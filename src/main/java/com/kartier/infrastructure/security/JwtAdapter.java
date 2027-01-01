package com.kartier.infrastructure.security;

import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Arrays;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Émission et lecture des JWT (HS256). Un jeton porte son titulaire ({@code sub}), son adresse, son rôle et, depuis #29, la
 * version des jetons du compte ({@code ver}) : un jeton n'atteste que ce qu'était le compte à son émission, et
 * {@code VerifierSessionUseCase} le confronte à la base à chaque requête.
 */
@Component
public class JwtAdapter implements GenerateTokenPort {

    /** Revendication de la version des jetons du compte (#29, ADR 0010). */
    static final String VERSION_JETONS = "ver";
    static final String ROLE = "role";

    private final SecretKey cleDeSignature;
    private final long expirationMs;

    /**
     * Le secret n'a pas de valeur par défaut : {@link CleJwt#depuis} le valide ici, donc au démarrage,
     * et l'application ne démarre pas s'il est absent ou faible (#23).
     */
    public JwtAdapter(@Value("${kartier.jwt.secret:}") String secret,
                      @Value("${kartier.jwt.expiration}") long expirationMs) {
        this.cleDeSignature = CleJwt.depuis(secret);
        this.expirationMs = expirationMs;
    }

    @Override
    public String generateToken(User user) {
        return Jwts.builder()
            .subject(user.getId().toString())
            .claim("email", user.getEmail())
            .claim(ROLE, user.getRole().name())
            .claim(VERSION_JETONS, user.getVersionJetons())
            .issuedAt(new Date())
            .expiration(new Date(System.currentTimeMillis() + expirationMs))
            .signWith(cleDeSignature)
            .compact();
    }

    /**
     * Les revendications d'un jeton authentique : signé par cette clé, non expiré, avec une date d'expiration, et dont le
     * titulaire est un identifiant. Vide sinon : la requête reste anonyme, comme avant #29. Un rôle inconnu ou une version
     * absente ou non entière sont rendus {@code null} : c'est à la vérification de session de refuser un tel jeton.
     */
    public Optional<RevendicationsJeton> lire(String jeton) {
        Claims revendications;
        try {
            revendications = Jwts.parser().verifyWith(cleDeSignature).build().parseSignedClaims(jeton).getPayload();
        } catch (JwtException | IllegalArgumentException illisible) {
            return Optional.empty();
        }
        if (revendications.getExpiration() == null) {
            return Optional.empty();
        }
        return titulaire(revendications.getSubject()).map(id -> new RevendicationsJeton(id,
            role(revendications.get(ROLE)), revendications.get(VERSION_JETONS) instanceof Integer version ? version : null));
    }

    private static Optional<UUID> titulaire(String sujet) {
        if (sujet == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(sujet));
        } catch (IllegalArgumentException pasUnIdentifiant) {
            return Optional.empty();
        }
    }

    private static UserRole role(Object revendication) {
        return Arrays.stream(UserRole.values())
            .filter(role -> role.name().equals(revendication))
            .findFirst()
            .orElse(null);
    }
}

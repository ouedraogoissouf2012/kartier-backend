package com.kartier.infrastructure.security;

import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

@Component
public class JwtAdapter implements GenerateTokenPort {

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
            .claim("role", user.getRole().name())
            .issuedAt(new Date())
            .expiration(new Date(System.currentTimeMillis() + expirationMs))
            .signWith(cleDeSignature)
            .compact();
    }

    public Claims extractClaims(String token) {
        return Jwts.parser()
            .verifyWith(cleDeSignature)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    public String extractUserId(String token) {
        return extractClaims(token).getSubject();
    }

    public boolean isTokenValid(String token) {
        try {
            return extractClaims(token).getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }
}

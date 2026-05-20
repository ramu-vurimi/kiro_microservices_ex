package com.example.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/**
 * JWT utility for auth-service: issues and parses HMAC-SHA256 signed tokens.
 *
 * <p>Token issuance is the sole responsibility of this service. The API Gateway
 * uses the same secret to validate tokens but never generates them.
 *
 * <p>Requirements: 2.1, 2.3, 2.5, 2.6
 */
@Slf4j
@Component
public class JwtUtil {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtUtil(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration}") long expirationMs) {
        // Derive a consistent HMAC-SHA256 key from the configured secret string.
        // The API Gateway must be configured with the same secret.
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /**
     * Generates a signed JWT for the given user.
     *
     * <p>The token subject is set to the userId string. The role is stored as a
     * custom {@code role} claim. Expiry is controlled by {@code jwt.expiration}
     * (milliseconds, default 86400000 = 24 hours).
     *
     * @param userId the user's UUID as a string (stored in the {@code sub} claim)
     * @param role   the user's role (e.g. {@code USER} or {@code ADMIN})
     * @return a compact, URL-safe JWT string
     */
    public String generateToken(String userId, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .subject(userId)
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    /**
     * Convenience overload that accepts a {@link UUID} userId.
     *
     * @param userId the user's UUID
     * @param role   the user's {@link Role}
     * @return a compact, URL-safe JWT string
     */
    public String generateToken(UUID userId, Role role) {
        return generateToken(userId.toString(), role.name());
    }

    /**
     * Extracts the {@code sub} claim (user ID) from a raw JWT string.
     *
     * @param token the raw JWT (without the "Bearer " prefix)
     * @return the userId stored in the subject claim
     * @throws JwtException if the token is malformed, expired, or has an invalid signature
     */
    public String extractUserId(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Extracts the {@code role} claim from a raw JWT string.
     *
     * @param token the raw JWT (without the "Bearer " prefix)
     * @return the role string (e.g. "USER" or "ADMIN")
     * @throws JwtException if the token is malformed, expired, or has an invalid signature
     */
    public String extractRole(String token) {
        return parseClaims(token).get("role", String.class);
    }

    /**
     * Checks whether a token's expiry timestamp is in the past.
     *
     * <p>Note: {@link #parseClaims(String)} already throws on an expired token, so
     * callers that have already parsed claims successfully will always get {@code false}
     * here. This method is provided as an explicit guard for callers that want to
     * distinguish expiry from other validation failures.
     *
     * @param token the raw JWT (without the "Bearer " prefix)
     * @return {@code true} if the token is expired, {@code false} otherwise
     */
    public boolean isTokenExpired(String token) {
        try {
            Date expiration = parseClaims(token).getExpiration();
            return expiration.before(new Date());
        } catch (JwtException e) {
            // A JwtException during parsing (e.g. ExpiredJwtException) means the token
            // is effectively expired or invalid — treat it as expired.
            log.debug("Token considered expired due to parse error: {}", e.getMessage());
            return true;
        }
    }

    /**
     * Validates the token signature and expiry, then returns the parsed {@link Claims}.
     *
     * @param token the raw JWT string
     * @return the verified {@link Claims}
     * @throws JwtException if the token is invalid for any reason
     */
    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}

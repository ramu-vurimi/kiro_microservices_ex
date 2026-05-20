package com.example.gateway;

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

/**
 * Stateless JWT utility for the API Gateway.
 *
 * <p>Parses and validates Bearer tokens signed with HMAC-SHA256. The gateway
 * only reads claims — it never issues tokens. Token issuance is the sole
 * responsibility of auth-service.
 *
 * <p>Requirements: 1.5, 1.6, 1.7
 */
@Slf4j
@Component
public class JwtUtil {

    private final SecretKey signingKey;

    public JwtUtil(@Value("${jwt.secret}") String secret) {
        // Derive a consistent HMAC-SHA256 key from the configured secret string.
        // The same secret must be used by auth-service when signing tokens.
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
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

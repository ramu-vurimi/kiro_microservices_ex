package com.example.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link JwtUtil}.
 *
 * <p>Covers JWT claim extraction and expiry detection for the API Gateway's
 * stateless token-parsing logic.
 *
 * <p>Requirements: 1.5, 1.6, 1.7
 */
@DisplayName("JwtUtil")
class JwtUtilTest {

    /** Must be at least 32 bytes for HMAC-SHA256. */
    private static final String TEST_SECRET = "test-secret-key-that-is-long-enough-for-hmac-sha256";

    private JwtUtil jwtUtil;
    private SecretKey signingKey;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil(TEST_SECRET);
        signingKey = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    }

    // -------------------------------------------------------------------------
    // extractUserId
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("extractUserId returns the subject claim from a valid token")
    void extractUserId_validToken_returnsSubject() {
        String userId = UUID.randomUUID().toString();
        String token = buildToken(userId, "USER", futureExpiry());

        assertThat(jwtUtil.extractUserId(token)).isEqualTo(userId);
    }

    @Test
    @DisplayName("extractUserId throws on a token signed with a different secret")
    void extractUserId_wrongSecret_throwsJwtException() {
        String token = buildTokenWithSecret("wrong-secret-key-that-is-long-enough-for-hmac", "user-1", "USER", futureExpiry());

        assertThatThrownBy(() -> jwtUtil.extractUserId(token))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }

    @Test
    @DisplayName("extractUserId throws on a malformed token string")
    void extractUserId_malformedToken_throwsJwtException() {
        assertThatThrownBy(() -> jwtUtil.extractUserId("not.a.valid.jwt"))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }

    @Test
    @DisplayName("extractUserId throws on an expired token")
    void extractUserId_expiredToken_throwsJwtException() {
        String token = buildToken("user-1", "USER", pastExpiry());

        assertThatThrownBy(() -> jwtUtil.extractUserId(token))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }

    // -------------------------------------------------------------------------
    // extractRole
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("extractRole returns USER from a USER token")
    void extractRole_userToken_returnsUser() {
        String token = buildToken(UUID.randomUUID().toString(), "USER", futureExpiry());

        assertThat(jwtUtil.extractRole(token)).isEqualTo("USER");
    }

    @Test
    @DisplayName("extractRole returns ADMIN from an ADMIN token")
    void extractRole_adminToken_returnsAdmin() {
        String token = buildToken(UUID.randomUUID().toString(), "ADMIN", futureExpiry());

        assertThat(jwtUtil.extractRole(token)).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("extractRole throws on an expired token")
    void extractRole_expiredToken_throwsJwtException() {
        String token = buildToken("user-1", "ADMIN", pastExpiry());

        assertThatThrownBy(() -> jwtUtil.extractRole(token))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }

    // -------------------------------------------------------------------------
    // isTokenExpired
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("isTokenExpired returns false for a valid, non-expired token")
    void isTokenExpired_validToken_returnsFalse() {
        String token = buildToken("user-1", "USER", futureExpiry());

        assertThat(jwtUtil.isTokenExpired(token)).isFalse();
    }

    @Test
    @DisplayName("isTokenExpired returns true for an expired token")
    void isTokenExpired_expiredToken_returnsTrue() {
        String token = buildToken("user-1", "USER", pastExpiry());

        assertThat(jwtUtil.isTokenExpired(token)).isTrue();
    }

    @Test
    @DisplayName("isTokenExpired returns true for a malformed token")
    void isTokenExpired_malformedToken_returnsTrue() {
        assertThat(jwtUtil.isTokenExpired("garbage.token.value")).isTrue();
    }

    @Test
    @DisplayName("isTokenExpired returns true for a token signed with a different secret")
    void isTokenExpired_wrongSecret_returnsTrue() {
        String token = buildTokenWithSecret("wrong-secret-key-that-is-long-enough-for-hmac", "user-1", "USER", futureExpiry());

        assertThat(jwtUtil.isTokenExpired(token)).isTrue();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String buildToken(String userId, String role, Date expiry) {
        return buildTokenWithKey(signingKey, userId, role, expiry);
    }

    private String buildTokenWithSecret(String secret, String userId, String role, Date expiry) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        return buildTokenWithKey(key, userId, role, expiry);
    }

    private String buildTokenWithKey(SecretKey key, String userId, String role, Date expiry) {
        return Jwts.builder()
                .subject(userId)
                .claim("role", role)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }

    /** Returns an expiry 1 hour in the future. */
    private Date futureExpiry() {
        return new Date(System.currentTimeMillis() + 3_600_000L);
    }

    /** Returns an expiry 1 hour in the past. */
    private Date pastExpiry() {
        return new Date(System.currentTimeMillis() - 3_600_000L);
    }
}

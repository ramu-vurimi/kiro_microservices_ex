package com.example.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link PasswordResetToken} entities.
 * Provides lookup by token string used during the password-reset flow.
 */
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    /**
     * Find a password reset token by its unique token string.
     *
     * @param token the token string to search for
     * @return an {@link Optional} containing the token entity if found, or empty
     */
    Optional<PasswordResetToken> findByToken(String token);
}

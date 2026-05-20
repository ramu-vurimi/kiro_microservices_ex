package com.example.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Core business logic for authentication and password management.
 *
 * <p>Requirements: 2.1, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.4, 3.5, 3.6
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;

    /**
     * Registers a new user with role USER.
     *
     * @param req the registration request
     * @return an {@link AuthResponse} containing a signed JWT, username, and role
     * @throws DuplicateResourceException if the username or email is already taken
     */
    @Transactional
    public AuthResponse register(RegisterRequest req) {
        if (userRepository.existsByUsername(req.username())) {
            throw new DuplicateResourceException("Username already exists");
        }
        if (userRepository.existsByEmail(req.email())) {
            throw new DuplicateResourceException("Email already exists");
        }

        User user = User.builder()
                .username(req.username())
                .email(req.email())
                .passwordHash(passwordEncoder.encode(req.password()))
                .role(Role.USER)
                .createdAt(Instant.now())
                .build();

        userRepository.save(user);
        log.info("Registered new user: {}", user.getUsername());

        String token = jwtUtil.generateToken(user.getId(), user.getRole());
        return new AuthResponse(token, user.getUsername(), user.getRole().name());
    }

    /**
     * Authenticates a user by username and password.
     *
     * @param req the login request
     * @return an {@link AuthResponse} containing a signed JWT, username, and role
     * @throws InvalidCredentialsException if the username is unknown or the password is wrong
     */
    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByUsername(req.username())
                .orElseThrow(() -> {
                    log.warn("Login attempt for unknown username: {}", req.username());
                    return new InvalidCredentialsException("Invalid username or password");
                });

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            log.warn("Invalid password for username: {}", req.username());
            throw new InvalidCredentialsException("Invalid username or password");
        }

        String token = jwtUtil.generateToken(user.getId(), user.getRole());
        log.info("Successful login for username: {}", user.getUsername());
        return new AuthResponse(token, user.getUsername(), user.getRole().name());
    }

    /**
     * Changes the password for an authenticated user.
     *
     * @param userId the authenticated user's ID (from the {@code X-User-Id} header)
     * @param req    the change-password request
     * @throws ResourceNotFoundException   if the user ID is not found
     * @throws InvalidCredentialsException if the current password is incorrect
     */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Current password is incorrect");
        }

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
        log.info("Password changed for userId: {}", userId);
    }

    /**
     * Initiates the forgot-password flow by generating a single-use reset token.
     *
     * @param email the email address of the account
     * @return a {@link ForgotPasswordResponse} containing the reset token
     * @throws ResourceNotFoundException if no account is registered with the given email
     */
    @Transactional
    public ForgotPasswordResponse forgotPassword(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> {
                    log.warn("Forgot-password request for unknown email: {}", email);
                    return new ResourceNotFoundException("Email not found");
                });

        String rawToken = UUID.randomUUID().toString();
        PasswordResetToken resetToken = PasswordResetToken.builder()
                .token(rawToken)
                .user(user)
                .expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
                .used(false)
                .build();

        passwordResetTokenRepository.save(resetToken);
        log.info("Generated password reset token for user: {}", user.getUsername());

        return new ForgotPasswordResponse(rawToken);
    }

    /**
     * Resets a user's password using a valid, unexpired, unused reset token.
     *
     * @param req the reset-password request containing the token and new password
     * @throws TokenExpiredException if the token is invalid, expired, or already used
     */
    @Transactional
    public void resetPassword(ResetPasswordRequest req) {
        PasswordResetToken resetToken = passwordResetTokenRepository.findByToken(req.token())
                .orElseThrow(() -> new TokenExpiredException("Invalid or expired reset token"));

        if (resetToken.isUsed() || resetToken.getExpiresAt().isBefore(Instant.now())) {
            throw new TokenExpiredException("Invalid or expired reset token");
        }

        User user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);

        resetToken.setUsed(true);
        passwordResetTokenRepository.save(resetToken);

        log.info("Password successfully reset for user: {}", user.getUsername());
    }
}

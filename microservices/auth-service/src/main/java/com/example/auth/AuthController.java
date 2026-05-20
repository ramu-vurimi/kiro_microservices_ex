package com.example.auth;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST controller exposing authentication and password-management endpoints.
 *
 * <p>All identity information (userId) is read from the {@code X-User-Id} header
 * forwarded by the API Gateway after JWT validation. This service does NOT
 * perform independent JWT validation.
 *
 * <p>Requirements: 2.1, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.4, 3.5, 3.6
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * Register a new user account.
     *
     * @param req registration details (username, email, password)
     * @return 201 Created with {@link AuthResponse} containing a JWT
     */
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req) {
        AuthResponse response = authService.register(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Authenticate with username and password.
     *
     * @param req login credentials
     * @return 200 OK with {@link AuthResponse} containing a JWT
     */
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req) {
        AuthResponse response = authService.login(req);
        return ResponseEntity.ok(response);
    }

    /**
     * Change the password for the currently authenticated user.
     * The {@code X-User-Id} header is populated by the API Gateway from the JWT claims.
     *
     * @param userIdHeader the authenticated user's UUID (from {@code X-User-Id} header)
     * @param req          current and new password
     * @return 200 OK on success
     */
    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @RequestHeader("X-User-Id") String userIdHeader,
            @Valid @RequestBody ChangePasswordRequest req) {
        UUID userId = UUID.fromString(userIdHeader);
        authService.changePassword(userId, req);
        return ResponseEntity.ok().build();
    }

    /**
     * Initiate the forgot-password flow for the given email address.
     *
     * @param req the email address of the account
     * @return 200 OK with {@link ForgotPasswordResponse} containing the reset token
     */
    @PostMapping("/forgot-password")
    public ResponseEntity<ForgotPasswordResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest req) {
        ForgotPasswordResponse response = authService.forgotPassword(req.email());
        return ResponseEntity.ok(response);
    }

    /**
     * Reset a password using a valid single-use reset token.
     *
     * @param req the reset token and new password
     * @return 200 OK on success
     */
    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        authService.resetPassword(req);
        return ResponseEntity.ok().build();
    }
}

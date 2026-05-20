package com.example.auth;

/**
 * Response DTO returned after a forgot-password request.
 * Contains the single-use reset token (returned directly for dev convenience;
 * in production this would be sent via email).
 */
public record ForgotPasswordResponse(
        String resetToken
) {}

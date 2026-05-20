package com.example.auth;

/**
 * Response DTO returned after successful registration or login.
 */
public record AuthResponse(
        String token,
        String username,
        String role
) {}

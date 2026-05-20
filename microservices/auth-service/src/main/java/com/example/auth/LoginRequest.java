package com.example.auth;

import jakarta.validation.constraints.NotBlank;

/**
 * Request DTO for user login.
 */
public record LoginRequest(
        @NotBlank String username,
        @NotBlank String password
) {}

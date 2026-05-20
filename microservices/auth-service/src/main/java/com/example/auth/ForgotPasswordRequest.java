package com.example.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Request DTO for initiating the forgot-password flow.
 */
public record ForgotPasswordRequest(
        @Email @NotBlank String email
) {}

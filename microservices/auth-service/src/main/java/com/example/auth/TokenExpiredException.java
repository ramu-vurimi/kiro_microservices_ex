package com.example.auth;

/**
 * Thrown when a password reset token is invalid, expired, or has already been used.
 * Maps to HTTP 400 Bad Request.
 */
public class TokenExpiredException extends RuntimeException {

    public TokenExpiredException(String message) {
        super(message);
    }
}

package com.example.auth;

/**
 * Thrown when authentication fails due to invalid username or password,
 * or when the current password supplied for a change-password request is wrong.
 * Maps to HTTP 401 Unauthorized.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException(String message) {
        super(message);
    }
}

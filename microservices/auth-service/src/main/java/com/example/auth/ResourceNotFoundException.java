package com.example.auth;

/**
 * Thrown when a requested resource cannot be found (e.g. unknown user ID or email).
 * Maps to HTTP 404 Not Found.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}

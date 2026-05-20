package com.example.auth;

/**
 * Thrown when a resource with the same unique identifier already exists
 * (e.g. duplicate username or email during registration).
 * Maps to HTTP 409 Conflict.
 */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}

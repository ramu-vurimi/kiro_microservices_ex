package com.example.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link User} entities.
 * Provides lookup methods used during authentication and registration.
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Find a user by their unique username.
     *
     * @param username the username to search for
     * @return an {@link Optional} containing the user if found, or empty
     */
    Optional<User> findByUsername(String username);

    /**
     * Find a user by their unique email address.
     *
     * @param email the email address to search for
     * @return an {@link Optional} containing the user if found, or empty
     */
    Optional<User> findByEmail(String email);

    /**
     * Check whether a user with the given username already exists.
     *
     * @param username the username to check
     * @return {@code true} if a user with this username exists
     */
    boolean existsByUsername(String username);

    /**
     * Check whether a user with the given email address already exists.
     *
     * @param email the email address to check
     * @return {@code true} if a user with this email exists
     */
    boolean existsByEmail(String email);
}

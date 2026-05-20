package com.example.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API Gateway — single entry point for all client requests.
 *
 * <p>Routes HTTP traffic to downstream microservices after validating JWTs
 * and enforcing role-based access control. Runs on port 8080.
 *
 * <p>Requirements: 1.9
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}

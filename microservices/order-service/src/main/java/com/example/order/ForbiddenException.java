package com.example.order;

public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) { super(message); }
}

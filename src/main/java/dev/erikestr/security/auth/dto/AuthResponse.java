package dev.erikestr.security.auth.dto;

public record AuthResponse(
        String token,
        String username,
        String email,
        String role) {

}

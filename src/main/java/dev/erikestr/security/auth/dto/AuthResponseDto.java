package dev.erikestr.security.auth.dto;

public record AuthResponseDto(
        String token,
        String username,
        String email,
        String role) {

}

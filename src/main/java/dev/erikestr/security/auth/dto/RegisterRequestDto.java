package dev.erikestr.security.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequestDto(

        @NotBlank(message = "Username is required")
        @Size(min = 4, max = 32, message = "Username must be between 4 and 32 characters")
        String username,


        @NotBlank(message = "Password is required")
        @Size(min = 8, message = "Password must be at least 8 characters")
        String password,

        
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        String email) {

}

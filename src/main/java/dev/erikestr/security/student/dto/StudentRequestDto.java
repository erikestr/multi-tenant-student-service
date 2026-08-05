package dev.erikestr.security.student.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record StudentRequestDto(
        @NotBlank(message = "Name cannot be empty or blank") String name,

        @Min(value = 0, message = "Marks cannot be negative") 
        @Max(value = 100, message = "Marks cannot exceed 100")
        int marks) {
}

package dev.erikestr.security.student.dto;

import dev.erikestr.security.student.entity.Student;

public record StudentResponseDto(Long id, String name, int marks) {

    public static StudentResponseDto fromEntity(Student student) {
        return new StudentResponseDto(
                student.getId(),
                student.getName(),
                student.getMarks());
    }
}

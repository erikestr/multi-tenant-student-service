package dev.erikestr.security.student.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.erikestr.security.student.dto.StudentRequestDto;
import dev.erikestr.security.student.dto.StudentResponseDto;
import dev.erikestr.security.student.entity.Student;
import dev.erikestr.security.student.exception.StudentNotFoundException;
import dev.erikestr.security.student.repository.StudentRepository;

@Service
public class StudentService {

    private final StudentRepository studentRepository;

    public StudentService(StudentRepository studentRepository) {
        this.studentRepository = studentRepository;
    }

    @Transactional(readOnly = true)
    public Page<StudentResponseDto> getAllStudents(Pageable pageable) {

        return studentRepository.findAll(pageable)
                .map(StudentResponseDto::fromEntity);
    }

    @Transactional(readOnly = true)
    public StudentResponseDto getStudentById(Long id) {

        return studentRepository
                .findById(id)
                .map(StudentResponseDto::fromEntity)
                .orElseThrow(() -> new StudentNotFoundException(id));
    }

    @Transactional
    public StudentResponseDto createStudent(StudentRequestDto request) {
        Student student = new Student();
        student.setName(request.name());
        student.setMarks(request.marks());

        Student savedStudent = studentRepository.save(student);
        return StudentResponseDto.fromEntity(savedStudent);
    }
}

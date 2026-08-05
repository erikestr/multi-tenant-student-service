package dev.erikestr.security.student.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import dev.erikestr.security.student.entity.Student;

public interface StudentRepository extends JpaRepository<Student, Long> {

}

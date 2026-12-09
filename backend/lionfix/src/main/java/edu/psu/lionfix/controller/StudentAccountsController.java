package edu.psu.lionfix.controller;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.AccountActiveRequest;
import edu.psu.lionfix.dto.StudentRequest;
import edu.psu.lionfix.service.StudentAccountsService;

// Handle administrator requests to manage student accounts.
@RestController
public class StudentAccountsController {

    private final StudentAccountsService service;

    public StudentAccountsController(StudentAccountsService service) {
        this.service = service;
    }

    @GetMapping("/api/administrator/students")
    public List<Map<String, Object>> getStudents() {
        return service.getStudents();
    }

    @PostMapping("/api/administrator/students")
    public Map<String, Object> createStudent(
            @Valid @RequestBody StudentRequest input) {

        return service.createStudent(input);
    }

    @PutMapping("/api/administrator/students/{id}")
    public Map<String, String> updateStudent(
            @PathVariable("id") long id,
            @Valid @RequestBody StudentRequest input) {

        return service.updateStudent(id, input);
    }

    @PatchMapping("/api/administrator/students/{id}/active")
    public Map<String, String> setStudentActive(
            @PathVariable("id") long id,
            @RequestBody AccountActiveRequest input) {

        return service.setStudentActive(id, input);
    }

    @ExceptionHandler(StudentAccountsService.StudentAccountException.class)
    public ResponseEntity<Map<String, String>> handleStudentAccountException(
            StudentAccountsService.StudentAccountException exception) {

        return ResponseEntity
                .status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}
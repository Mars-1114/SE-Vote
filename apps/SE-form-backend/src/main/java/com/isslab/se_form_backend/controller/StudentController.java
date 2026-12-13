package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.service.impl.StudentService;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/students")
@PreAuthorize("hasRole('ADMIN')")
public class StudentController {
    private final StudentService students;

    public StudentController(StudentService students) {
        this.students = students;
    }

    @GetMapping
    public Map<String, Object> list() {
        return Map.of("items", students.profiles());
    }

    @GetMapping("/{studentId}")
    public StudentProfile get(@PathVariable String studentId) {
        return students.profile(studentId);
    }

    @PostMapping
    public ResponseEntity<StudentProfile> create(@RequestBody JsonNode body) {
        return ResponseEntity.status(201).body(students.create(AccountInputs.profile(body)));
    }

    @PostMapping("/import")
    public ResponseEntity<StudentService.ImportResult> importRoster(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(201).body(students.importRoster(file));
    }

    @PatchMapping("/{studentId}")
    public StudentProfile patch(@PathVariable String studentId, @RequestBody JsonNode body) {
        AccountInputs.object(body, "name", "email");
        Map<String, String> updates = new HashMap<>();
        body.fieldNames().forEachRemaining(field -> updates.put(field,
                AccountInputs.bounded(AccountInputs.string(body, field), field)));
        return students.patch(studentId, updates);
    }

    @DeleteMapping("/{studentId}")
    public ResponseEntity<Void> delete(@PathVariable String studentId) {
        students.deleteStudentById(studentId);
        return ResponseEntity.noContent().build();
    }
}

package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.security.JwtUtil;
import com.isslab.se_form_backend.security.property.AdminAuthProperties;
import com.isslab.se_form_backend.security.service.StudentUserDetailsService.ReviewerDetails;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.core.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager manager;
    private final JwtUtil jwt;
    private final AdminAuthProperties admin;
    private final StudentRepository students;
    private final ReviewerRepository reviewers;

    public AuthController(AuthenticationManager manager, JwtUtil jwt, AdminAuthProperties admin,
                          StudentRepository students, ReviewerRepository reviewers) {
        this.manager = manager;
        this.jwt = jwt;
        this.admin = admin;
        this.students = students;
        this.reviewers = reviewers;
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody JsonNode body) {
        AccountInputs.object(body, "username", "password");
        String username = AccountInputs.string(body, "username");
        String password = AccountInputs.string(body, "password");
        // The configured administrator has no dependency on a student record.
        if (Objects.equals(admin.getUsername(), username)) {
            if (Objects.equals(admin.getPassword(), password)) {
                return new LoginResponse(jwt.generateAdminToken(username), false);
            }
            throw unauthenticated();
        }
        try {
            var authenticated = manager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
            var reviewer = (ReviewerDetails) authenticated.getPrincipal();
            return new LoginResponse(jwt.generateToken(reviewer.getUsername(), reviewer.credentialVersion()),
                    reviewer.mustChangePassword());
        } catch (AuthenticationException ex) {
            throw unauthenticated();
        }
    }

    @GetMapping("/me")
    public MeResponse me(Authentication auth) {
        var roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role).sorted().toList();
        if (roles.contains("ADMIN")) {
            return new MeResponse(auth.getName(), roles, null, null, null, null, false);
        }
        var student = students.findById(auth.getName()).orElseThrow(this::forbidden);
        var reviewer = reviewers.findById(auth.getName()).orElseThrow(this::forbidden);
        if (!student.getClassType()) throw forbidden();
        return new MeResponse(auth.getName(), roles, student.getStudentId(), student.getName(),
                student.getClassType(), reviewer.getIsQualified(), reviewer.isMustChangePassword());
    }

    private AccountProblem unauthenticated() {
        return new AccountProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Invalid credentials.");
    }

    private AccountProblem forbidden() {
        return new AccountProblem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Reviewer account required.");
    }

    public record LoginResponse(String token, boolean mustChangePassword) { }
    public record MeResponse(String username, List<String> roles, String studentId, String name,
                             Boolean classType, Boolean isQualified, boolean mustChangePassword) { }
}

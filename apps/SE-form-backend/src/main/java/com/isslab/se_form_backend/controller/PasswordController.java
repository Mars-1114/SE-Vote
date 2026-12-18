package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.service.impl.PasswordService;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/password")
public class PasswordController {
    private final PasswordService passwords;
    private final ReviewerRepository reviewers;

    public PasswordController(PasswordService passwords, ReviewerRepository reviewers) {
        this.passwords = passwords;
        this.reviewers = reviewers;
    }

    @PostMapping("/change")
    @PreAuthorize("(hasRole('USER') or hasRole('PASSWORD_CHANGE_REQUIRED')) and !hasRole('ADMIN')")
    public ResponseEntity<Void> change(@RequestBody JsonNode body, Authentication auth) {
        AccountInputs.object(body, "oldPassword", "newPassword");
        if (!reviewers.existsById(auth.getName())) {
            throw new AccountProblem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Reviewer account required.");
        }
        passwords.changePassword(auth.getName(), (UUID) auth.getCredentials(), AccountInputs.string(body, "oldPassword"),
                AccountInputs.string(body, "newPassword"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reset")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> reset(@RequestBody JsonNode body) {
        AccountInputs.object(body, "studentId", "temporaryPassword");
        passwords.resetPassword(AccountInputs.bounded(AccountInputs.string(body, "studentId"), "studentId"),
                AccountInputs.string(body, "temporaryPassword"));
        return ResponseEntity.noContent().build();
    }
}

package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static com.isslab.se_form_backend.constant.MyConstant.DEFAULT_PASSWORD;

public class PasswordService {
    private final PasswordEncoder encoder;
    private final ReviewerRepository reviewers;

    public PasswordService(PasswordEncoder encoder, ReviewerRepository reviewers) {
        this.encoder = encoder;
        this.reviewers = reviewers;
    }

    @Transactional
    public void changePassword(String reviewerId, UUID credentialVersion, String oldPassword, String newPassword) {
        validateReplacement(newPassword, "newPassword");
        var reviewer = reviewers.findByIdForUpdate(reviewerId).orElseThrow(AccountProblem::notFound);
        if (!reviewer.getCredentialVersion().equals(credentialVersion) || !encoder.matches(oldPassword, reviewer.getPasswordHashed())) {
            throw new AccountProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Invalid credentials.");
        }
        if (oldPassword.equals(newPassword)) throw AccountProblem.invalid("newPassword", "choose a different password");
        reviewer.setPasswordHashed(encoder.encode(newPassword));
        reviewer.setMustChangePassword(false);
        reviewer.setCredentialVersion(UUID.randomUUID());
        reviewers.saveAndFlush(reviewer);
    }

    @Transactional
    public void resetPassword(String reviewerId, String temporaryPassword) {
        validateReplacement(temporaryPassword, "temporaryPassword");
        var reviewer = reviewers.findByIdForUpdate(reviewerId).orElseThrow(AccountProblem::notFound);
        if (encoder.matches(temporaryPassword, reviewer.getPasswordHashed())) {
            throw AccountProblem.invalid("temporaryPassword", "choose a different password");
        }
        reviewer.setPasswordHashed(encoder.encode(temporaryPassword));
        reviewer.setMustChangePassword(true);
        reviewer.setCredentialVersion(UUID.randomUUID());
        reviewers.saveAndFlush(reviewer);
    }

    private static void validateReplacement(String password, String field) {
        AccountInputs.newPassword(password, field);
        if (DEFAULT_PASSWORD.equals(password)) throw AccountProblem.invalid(field, "choose a different password");
    }
}

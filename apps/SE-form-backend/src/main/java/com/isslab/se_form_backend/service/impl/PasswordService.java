package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import static com.isslab.se_form_backend.constant.MyConstant.DEFAULT_PASSWORD;

public class PasswordService {
    private final PasswordEncoder encoder;
    private final ReviewerRepository reviewers;

    public PasswordService(PasswordEncoder encoder, ReviewerRepository reviewers) {
        this.encoder = encoder;
        this.reviewers = reviewers;
    }

    @Transactional
    public void changePassword(String reviewerId, String oldPassword, String newPassword) {
        AccountInputs.newPassword(newPassword);
        var reviewer = reviewers.findById(reviewerId).orElseThrow(AccountProblem::notFound);
        if (!encoder.matches(oldPassword, reviewer.getPasswordHashed())) {
            throw new AccountProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Invalid credentials.");
        }
        reviewer.setPasswordHashed(encoder.encode(newPassword));
        reviewers.saveAndFlush(reviewer);
    }

    @Transactional
    public void resetPassword(String reviewerId) {
        var reviewer = reviewers.findById(reviewerId).orElseThrow(AccountProblem::notFound);
        reviewer.setPasswordHashed(encoder.encode(DEFAULT_PASSWORD));
        reviewers.saveAndFlush(reviewer);
    }
}

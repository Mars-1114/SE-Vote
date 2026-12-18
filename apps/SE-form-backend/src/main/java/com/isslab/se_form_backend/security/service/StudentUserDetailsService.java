package com.isslab.se_form_backend.security.service;

import com.isslab.se_form_backend.persistence.repository.StudentRepository;
import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import org.springframework.security.core.userdetails.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.List;
import java.util.UUID;

public class StudentUserDetailsService implements UserDetailsService {
    private final StudentRepository students;
    private final ReviewerRepository reviewers;

    public StudentUserDetailsService(StudentRepository students, ReviewerRepository reviewers) {
        this.students = students;
        this.reviewers = reviewers;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var student = students.findById(username).filter(row -> Boolean.TRUE.equals(row.getClassType()))
                .orElseThrow(() -> new UsernameNotFoundException("Reviewer account not found"));
        var reviewer = reviewers.findById(username)
                .orElseThrow(() -> new UsernameNotFoundException("Reviewer account not found"));
        // Qualification controls voting, not account access; T05 rechecks it on submission.
        return new ReviewerDetails(student.getStudentId(), reviewer.getPasswordHashed(),
                reviewer.getCredentialVersion(), reviewer.isMustChangePassword());
    }

    public static final class ReviewerDetails extends User {
        private final UUID credentialVersion;
        private final boolean mustChangePassword;

        ReviewerDetails(String username, String password, UUID credentialVersion, boolean mustChangePassword) {
            super(username, password, List.of(new SimpleGrantedAuthority("ROLE_USER")));
            this.credentialVersion = credentialVersion;
            this.mustChangePassword = mustChangePassword;
        }

        public UUID credentialVersion() { return credentialVersion; }
        public boolean mustChangePassword() { return mustChangePassword; }
    }
}

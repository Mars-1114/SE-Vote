package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.helper.CsvReader;
import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.persistence.repository.StudentRepository;
import com.isslab.se_form_backend.service.impl.PasswordService;
import com.isslab.se_form_backend.service.impl.StudentService;
import com.isslab.se_form_backend.util.CourseTime;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
public class SeFormBackendConfig {
    @Bean public CsvReader csvReader() { return new CsvReader(); }

    @Bean public StudentService studentService(PasswordEncoder encoder, StudentRepository students,
                                               ReviewerRepository reviewers, CsvReader reader) {
        return new StudentService(encoder, students, reviewers, reader);
    }

    @Bean public PasswordService passwordService(PasswordEncoder encoder, ReviewerRepository reviewers) {
        return new PasswordService(encoder, reviewers);
    }

    @Bean public CsvWriter csvWriter(CourseTime time) { return new CsvWriter(time); }
}

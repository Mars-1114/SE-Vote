package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.constant.MyConstant;
import com.isslab.se_form_backend.helper.CsvReader;
import com.isslab.se_form_backend.model.ClassType;
import com.isslab.se_form_backend.model.Student;
import com.isslab.se_form_backend.model.StudentUpdate;
import com.isslab.se_form_backend.persistence.entity.StudentEntity;
import com.isslab.se_form_backend.persistence.entity.ReviewerEntity;
import com.isslab.se_form_backend.persistence.repository.StudentRepository;
import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.repository.LegacyPersistenceUnavailableException;
import com.isslab.se_form_backend.service.AbstractStudentService;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.util.stream.Collectors;

public class StudentService extends AbstractStudentService {
    private final PasswordEncoder passwordEncoder;
    private final StudentRepository students;
    private final ReviewerRepository reviewers;
    private final CsvReader csvReader;

    public StudentService(PasswordEncoder passwordEncoder, StudentRepository students, ReviewerRepository reviewers, CsvReader csvReader) {
        this.passwordEncoder = passwordEncoder;
        this.students = students;
        this.reviewers = reviewers;
        this.csvReader = csvReader;
    }

    @Transactional
    public StudentProfile create(StudentProfile input) {
        AccountInputs.validate(input);
        insert(input, null);
        return input;
    }

    public record ImportResult(int studentsCreated, int reviewersCreated) { }

    @Transactional
    public ImportResult importRoster(MultipartFile file) {
        var rows = csvReader.loadStudentsFromCsv(file);
        // Preflight the whole file; the insert-only query also protects against races.
        for (var row : rows) {
            if (students.existsById(row.student().studentId())) throw duplicate(row.row());
        }
        int reviewerCount = 0;
        for (var row : rows) {
            insert(row.student(), row.row());
            if (row.student().classType()) reviewerCount++;
        }
        return new ImportResult(rows.size(), reviewerCount);
    }

    private void insert(StudentProfile input, Long row) {
        if (students.insertIfAbsent(input.studentId(), input.name(), input.classType(), input.email()) != 1) throw duplicate(row);
        if (input.classType()) {
            reviewers.saveAndFlush(ReviewerEntity.builder().reviewerId(input.studentId()).isQualified(true)
                    .passwordHashed(passwordEncoder.encode(MyConstant.DEFAULT_PASSWORD)).build());
        }
    }

    private AccountProblem duplicate(Long row) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("field", "studentId"); detail.put("reason", "student already exists");
        if (row != null) detail.put("row", row);
        return new AccountProblem(HttpStatus.CONFLICT, "DUPLICATE_STUDENT", "Student already exists.", List.of(detail));
    }

    @Transactional(readOnly = true)
    public StudentProfile profile(String id) { return profile(entity(id)); }

    @Transactional(readOnly = true)
    public List<StudentProfile> profiles() {
        return students.findAll(Sort.by("studentId")).stream().map(StudentService::profile).toList();
    }

    @Transactional
    public StudentProfile patch(String id, Map<String, String> updates) {
        StudentEntity student = entity(id);
        if (updates.containsKey("name")) student.setName(AccountInputs.bounded(updates.get("name"), "name"));
        if (updates.containsKey("email")) student.setEmail(AccountInputs.bounded(updates.get("email"), "email"));
        students.saveAndFlush(student);
        return profile(student);
    }

    @Override
    @Transactional
    public void deleteStudentById(String id) {
        StudentEntity student = entity(id);
        try {
            reviewers.findById(id).ifPresent(reviewers::delete);
            reviewers.flush();
            students.delete(student);
            students.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new AccountProblem(HttpStatus.CONFLICT, "STUDENT_IN_USE", "Student is referenced by course records.");
        }
    }

    private StudentEntity entity(String id) {
        AccountInputs.bounded(id, "studentId");
        return students.findById(id).orElseThrow(AccountProblem::notFound);
    }

    private static StudentProfile profile(StudentEntity student) {
        return new StudentProfile(student.getStudentId(), student.getName(), student.getClassType(), student.getEmail());
    }

    // Read adapters for callers scheduled for later tasks; never reconstruct a counter or credential.
    @Override public Set<String> getAllStudentIds() { return students.findAll().stream().map(StudentEntity::getStudentId).collect(Collectors.toSet()); }
    @Override public boolean isReviewer(String id) { return entity(id).getClassType(); }
    @Override public boolean isPresenter(String id) { return !entity(id).getClassType(); }
    @Override public String getNameByStudentId(String id) { return entity(id).getName(); }
    @Override public Student getStudentById(String id) {
        var student = entity(id);
        return Student.builder().studentId(id).name(student.getName()).email(student.getEmail())
                .classType(student.getClassType() ? ClassType.DAY : ClassType.ON_SERVICE).build();
    }
    // Old write signatures/attendance operations stay unavailable until their caller tasks.
    @Override public void createSingleStudent(Student input) { throw new LegacyPersistenceUnavailableException(); }
    @Override public void createMultiStudents(MultipartFile file) { throw new LegacyPersistenceUnavailableException(); }
    @Override public void updateStudentById(StudentUpdate input) { throw new LegacyPersistenceUnavailableException(); }
    @Override public Set<Student> checkEligibility() { throw new LegacyPersistenceUnavailableException(); }
    @Override public void setClassSkipped(String id) { throw new LegacyPersistenceUnavailableException(); }
}

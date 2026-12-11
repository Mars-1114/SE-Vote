package com.isslab.se_form_backend.persistence;

import com.isslab.se_form_backend.config.PersistenceConfig;
import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.persistence.entity.id.*;
import com.isslab.se_form_backend.persistence.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/** Runs only with -Ppostgres-tests verify against an explicitly supplied empty database. */
@DataJpaTest(showSql = false, properties = {
        "spring.config.location=optional:classpath:/t03-isolated-test.yaml",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "spring.jpa.properties.hibernate.jdbc.time_zone=UTC"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = PersistenceSchemaIT.RepositoryConfiguration.class)
class PersistenceSchemaIT {
    @Configuration(proxyBeanMethods = false)
    @Import(PersistenceConfig.class)
    static class RepositoryConfiguration { }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws Exception {
        // Explicit properties only: never discover or load the private application.yaml.
        String url = required("test.database.url");
        String user = required("test.database.username");
        String password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password);
             var statement = connection.createStatement()) {
            // Execute the complete PostgreSQL script, including its dollar-quoted guard.
            statement.execute(schemaSql());
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
    }

    private static String required(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Supply -D" + name + " for an isolated, empty PostgreSQL database");
        }
        return value;
    }

    private static String schemaSql() throws Exception {
        return new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8);
    }

    @Autowired StudentRepository students;
    @Autowired PresenterRepository presenters;
    @Autowired ReviewerRepository reviewers;
    @Autowired PresenterGradeRepository presenterGrades;
    @Autowired ReviewerGradeRepository reviewerGrades;
    @Autowired FormSubmissionRepository submissions;
    @Autowired AbsenceRepository absences;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired ConfigurableEnvironment environment;

    private void student(String id, boolean daytime) {
        students.saveAndFlush(StudentEntity.builder().studentId(id).name("測試 " + id)
                .classType(daytime).email(id + "@example.edu").build());
    }

    private void reviewer(String id) {
        student(id, true);
        reviewers.saveAndFlush(ReviewerEntity.builder().reviewerId(id).passwordHashed("test-hash").build());
    }

    private void presenter(String id, int week, int order) {
        if (!students.existsById(id)) student(id, false);
        presenters.saveAndFlush(PresenterEntity.builder().presenterId(id).week(week).presentOrder(order).build());
    }

    private void ballotFixture() {
        reviewer("R1");
        presenter("P1", 1, 1);
        presenter("P2", 1, 2);
    }

    private FormSubmissionEntity ballot(int week, String best, String worst) {
        return FormSubmissionEntity.builder().reviewerId("R1").week(week)
                .bestPresenterId(best).worstPresenterId(worst).comment("課程回饋")
                .submissionDateTime(OffsetDateTime.parse("2026-12-11T00:00:00.987+08:00")).build();
    }

    @Test
    void schemaHasExactlySevenTablesAndEightForeignKeys() {
        assertThat(jdbc.queryForList("select table_name from information_schema.tables where table_schema=current_schema() and table_type='BASE TABLE'", String.class))
                .containsExactlyInAnyOrder("student", "presenter", "reviewer", "presenter_grade", "reviewer_grade", "form_submission", "absence");
        assertThat(entityManager.getMetamodel().getEntities()).hasSize(7);
        Map<String, List<String>> keys = Map.of(
                "student", List.of("student_id"), "reviewer", List.of("reviewer_id"),
                "presenter", List.of("presenter_id", "week"), "presenter_grade", List.of("presenter_id", "week"),
                "reviewer_grade", List.of("reviewer_id", "week"), "form_submission", List.of("reviewer_id", "week"),
                "absence", List.of("student_id", "week"));
        keys.forEach((table, expected) -> assertThat(jdbc.queryForList(
                "select k.column_name from information_schema.table_constraints t join information_schema.key_column_usage k "
                        + "on t.constraint_schema=k.constraint_schema and t.constraint_name=k.constraint_name "
                        + "where t.constraint_schema=current_schema() and t.table_name=? and t.constraint_type='PRIMARY KEY' order by k.ordinal_position",
                String.class, table)).containsExactlyElementsOf(expected));
        assertThat(environment.getProperty("spring.config.location")).isEqualTo("optional:classpath:/t03-isolated-test.yaml");
        assertThat(environment.getPropertySources().stream().map(source -> source.getName()).toList())
                .noneMatch(name -> name.contains("application.yaml"));
        assertThat(jdbc.queryForObject("select count(*) from information_schema.table_constraints where constraint_schema=current_schema() and constraint_type='FOREIGN KEY'", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForList("select column_name from information_schema.columns where table_schema=current_schema() and table_name='student'", String.class))
                .containsExactlyInAnyOrder("student_id", "name", "class_type", "email");
        assertThat(jdbc.queryForList("select column_name from information_schema.columns where table_schema=current_schema() and table_name='reviewer_grade'", String.class))
                .containsExactlyInAnyOrder("reviewer_id", "week", "support_a", "support_c", "grade");
        assertThat(jdbc.queryForList("select data_type from information_schema.columns where table_schema=current_schema() and column_name='week'", String.class))
                .hasSize(5).containsOnly("integer");
        assertThat(jdbc.queryForObject("select data_type from information_schema.columns where table_schema=current_schema() and table_name='form_submission' and column_name='submission_date_time'", String.class))
                .isEqualTo("timestamp with time zone");
    }

    @Test
    void stringStudentKeysPreserveLeadingZerosAndBooleanRoleMapping() {
        student("000001", false);
        reviewer("000002");
        entityManager.clear();
        assertThat(students.findById("000001").orElseThrow().getClassType()).isFalse();
        assertThat(students.findById("000002").orElseThrow().getClassType()).isTrue();
        assertThat(students.findAllByClassType(true)).extracting(StudentEntity::getStudentId).containsExactly("000002");
        assertThat(reviewers.findAllByIsQualifiedTrue()).extracting(ReviewerEntity::getReviewerId).containsExactly("000002");
        assertThat(jdbc.queryForObject("select class_type from student where student_id='000001'", Boolean.class)).isFalse();
    }

    @Test
    void databaseDefaultsMatchEntityDefaults() {
        student("R1", true);
        jdbc.update("insert into reviewer(reviewer_id,password_hashed) values ('R1','test-hash')");
        jdbc.update("insert into absence(student_id,week) values ('R1',1)");
        assertThat(reviewers.findById("R1").orElseThrow().getIsQualified()).isTrue();
        assertThat(absences.findById(new StudentWeekId("R1", 1)).orElseThrow().getLeave()).isFalse();
    }

    @Test
    void compositeKeysAllowMultipleWeeksAndNullableGradesRetainPrecision() {
        reviewer("R1");
        presenter("P1", 1, 1);
        presenter("P1", 2, 1);
        presenterGrades.saveAndFlush(PresenterGradeEntity.builder().presenterId("P1").week(1).grade(null).build());
        presenterGrades.saveAndFlush(PresenterGradeEntity.builder().presenterId("P1").week(2).grade(88.249).build());
        reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(1).build());
        reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(2).grade(0.0).build());
        entityManager.clear();
        assertThat(presenters.findAll()).hasSize(2);
        assertThat(presenters.findById(new PresenterWeekId("P1", 2))).isPresent();
        assertThat(presenterGrades.findById(new PresenterWeekId("P1", 1)).orElseThrow().getGrade()).isNull();
        assertThat(presenterGrades.findById(new PresenterWeekId("P1", 2)).orElseThrow().getGrade()).isEqualTo(88.249);
        var leaveGrade = reviewerGrades.findById(new ReviewerWeekId("R1", 1)).orElseThrow();
        assertThat(leaveGrade.getGrade()).isNull();
        assertThat(leaveGrade.getSupportA()).isNull();
        assertThat(leaveGrade.getSupportC()).isNull();
        assertThat(reviewerGrades.findById(new ReviewerWeekId("R1", 2)).orElseThrow().getGrade()).isZero();
    }

    @Test
    void votingAndRollCallBallotsRoundTripWithUtcPlusEightSeconds() {
        ballotFixture();
        submissions.saveAndFlush(ballot(1, "P1", "P2"));
        submissions.saveAndFlush(ballot(2, null, null));
        entityManager.clear();
        var vote = submissions.findById(new ReviewerWeekId("R1", 1)).orElseThrow();
        assertThat(vote.getBestPresenterId()).isEqualTo("P1");
        assertThat(vote.getWorstPresenterId()).isEqualTo("P2");
        assertThat(vote.getComment()).isEqualTo("課程回饋");
        assertThat(vote.getSubmissionDateTime()).isEqualTo(OffsetDateTime.parse("2026-12-11T00:00:00+08:00"));
        assertThat(vote.getSubmissionDateTime().getOffset()).isEqualTo(ZoneOffset.ofHours(8));
        assertThat(vote.getBestPresenter().getWeek()).isEqualTo(1);
        assertThat(vote.getWorstPresenter().getPresenterId()).isEqualTo("P2");
        var rollCall = submissions.findById(new ReviewerWeekId("R1", 2)).orElseThrow();
        assertThat(rollCall.getBestPresenterId()).isNull();
        assertThat(rollCall.getWorstPresenterId()).isNull();
        assertThat(submissions.existsByReviewerIdAndWeek("R1", 1)).isTrue();
    }

    @Test
    void repositoriesReplaceOneKeyWithoutCreatingDuplicatesAndCountAbsencesThroughWeek() {
        reviewer("R1");
        absences.saveAndFlush(AbsenceEntity.builder().studentId("R1").week(1).build());
        absences.saveAndFlush(AbsenceEntity.builder().studentId("R1").week(2).leave(true).build());
        absences.saveAndFlush(AbsenceEntity.builder().studentId("R1").week(3).build());
        absences.saveAndFlush(AbsenceEntity.builder().studentId("R1").week(5).build());
        assertThat(absences.countByStudentIdAndLeaveFalseAndWeekLessThanEqual("R1", 3)).isEqualTo(2);
        absences.saveAndFlush(AbsenceEntity.builder().studentId("R1").week(1).leave(true).build());
        entityManager.clear();
        assertThat(absences.count()).isEqualTo(4);
        assertThat(absences.findById(new StudentWeekId("R1", 1)).orElseThrow().getLeave()).isTrue();
        assertThat(absences.countByStudentIdAndLeaveFalseAndWeekLessThanEqual("R1", 3)).isEqualTo(1);
    }

    @Test
    void weeklyGradeAndScheduleQueriesUseTheRightIdentity() {
        reviewer("R1");
        reviewer("R2");
        reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(1).supportA(0.4).supportC(0.5).grade(100.0).build());
        reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R2").week(1).grade(0.0).build());
        presenter("P1", 1, 2);
        presenter("P2", 1, 1);
        assertThat(reviewerGrades.findAllByWeekAndGrade(1, 100.0)).extracting(ReviewerGradeEntity::getReviewerId).containsExactly("R1");
        assertThat(reviewerGrades.findAllByWeekOrderByReviewerIdAsc(1)).hasSize(2);
        assertThat(presenters.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(1)).extracting(PresenterEntity::getPresenterId).containsExactly("P2", "P1");
        assertThat(presenters.countByWeek(1)).isEqualTo(2);
    }

    @Test
    void missingReviewerStudentIsRejected() {
        assertThatThrownBy(() -> reviewers.saveAndFlush(ReviewerEntity.builder().reviewerId("missing").passwordHashed("hash").build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void missingPresenterStudentIsRejected() {
        assertThatThrownBy(() -> presenters.saveAndFlush(PresenterEntity.builder().presenterId("missing").week(1).presentOrder(1).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void missingGradeReviewerIsRejected() {
        assertThatThrownBy(() -> reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("missing").week(1).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void presenterGradeRequiresSameWeekSchedule() {
        presenter("P1", 1, 1);
        assertThatThrownBy(() -> presenterGrades.saveAndFlush(PresenterGradeEntity.builder().presenterId("P1").week(2).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void submissionRequiresReviewerIdentity() {
        presenter("P1", 1, 1);
        presenter("P2", 1, 2);
        assertThatThrownBy(() -> submissions.saveAndFlush(ballot(1, "P1", "P2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"best", "worst"})
    void bothChoiceForeignKeysRequireSameWeekPresenter(String missingChoice) {
        ballotFixture();
        presenter("P3", 2, 1);
        assertThatThrownBy(() -> submissions.saveAndFlush(ballot(1,
                missingChoice.equals("best") ? "P3" : "P1", missingChoice.equals("worst") ? "P3" : "P2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameBestAndWorstIsRejected() {
        ballotFixture();
        assertThatThrownBy(() -> submissions.saveAndFlush(ballot(1, "P1", "P1"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"best", "worst"})
    void halfNullBallotIsRejected(String missingChoice) {
        ballotFixture();
        assertThatThrownBy(() -> submissions.saveAndFlush(ballot(1,
                missingChoice.equals("best") ? null : "P1", missingChoice.equals("worst") ? null : "P2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1, 101, Double.NaN, Double.POSITIVE_INFINITY})
    void invalidReviewerGradeIsRejected(double grade) {
        reviewer("R1");
        assertThatThrownBy(() -> reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(1).grade(grade).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1, 101, Double.NaN, Double.POSITIVE_INFINITY})
    void invalidPresenterGradeIsRejected(double grade) {
        presenter("P1", 1, 1);
        assertThatThrownBy(() -> presenterGrades.saveAndFlush(PresenterGradeEntity.builder().presenterId("P1").week(1).grade(grade).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.01, 1.01, Double.NaN})
    void invalidSupportIsRejected(double support) {
        reviewer("R1");
        assertThatThrownBy(() -> reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(1).supportA(support).supportC(0.5).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void absenceRequiresStudent() {
        assertThatThrownBy(() -> absences.saveAndFlush(AbsenceEntity.builder().studentId("missing").week(1).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void nonPositiveWeekIsRejected() {
        reviewer("R1");
        assertThatThrownBy(() -> reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId("R1").week(0).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void nonPositivePresentationOrderIsRejected() {
        student("P1", false);
        assertThatThrownBy(() -> presenters.saveAndFlush(PresenterEntity.builder().presenterId("P1").week(1).presentOrder(0).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateCompositeKeyIsRejectedByDatabase() {
        presenter("P1", 1, 1);
        assertThatThrownBy(() -> jdbc.update("insert into presenter(presenter_id,week,present_order) values ('P1',1,2)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingReferencedStudentCannotCascadeCourseRecords() {
        presenter("P1", 1, 1);
        assertThatThrownBy(() -> { students.deleteById("P1"); students.flush(); }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void initializerRefusesExistingTablesInsteadOfResettingThem() throws Exception {
        student("marker", true);
        try (var connection = DriverManager.getConnection(required("test.database.url"), required("test.database.username"), required("test.database.password"));
             var statement = connection.createStatement()) {
            assertThatThrownBy(() -> statement.execute(schemaSql())).isInstanceOf(SQLException.class).hasMessageContaining("requires an empty schema");
        }
        assertThat(students.existsById("marker")).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema=current_schema() and table_type='BASE TABLE'", Integer.class)).isEqualTo(7);
    }
}

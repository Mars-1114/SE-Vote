package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.persistence.entity.id.*;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.service.impl.WeeklyGradingService;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.config.location=classpath:/application-example.yaml", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false", "spring.sql.init.mode=never", "spring.jpa.open-in-view=false",
        "admin.username=t09-admin", "admin.password=t09-admin-only",
        "jwt.secretKey=t09-integration-test-key-at-least-32-bytes"
})
class WeeklyGradingIT {
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) throws Exception {
        String url = required("test.database.url"), user = required("test.database.username"), password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA t09_grading");
            connection.setSchema("t09_grading");
            statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
        }
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=t09_grading");
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
    }
    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Supply disposable database property " + key);
        return value;
    }
    @Autowired WeeklyGradingService grading;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReviewerGradeRepository reviewerGrades;
    @Autowired PresenterGradeRepository presenterGrades;
    @Autowired ReviewerRepository reviewers;
    @Autowired AbsenceRepository absences;
    @Autowired ReviewerSupportCalculator support;
    @Autowired PresenterScoreCalculator score;
    @Autowired FormSubmissionRepository submissions;

    @BeforeEach void fixtures() {
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("t09_grading");
        jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
        for (int i = 0; i < 61; i++) reviewer(id(i));
        schedule(14, 3);
        for (int i = 0; i < 60; i++) ballot(id(i), 14, "P1", "P2");
        ballot(id(60), 14, "P2", "P1");
    }
    static String id(int i) { return "R%03d".formatted(i); }
    void reviewer(String id) {
        jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,true,?)", id, "同學 " + id, id + "@example.edu");
        jdbc.update("insert into reviewer(reviewer_id,password_hashed) values (?, 'test-hash')", id);
    }
    void schedule(int week, int count) {
        for (int i = 1; i <= count; i++) {
            String id = "P" + i;
            jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,false,?) on conflict do nothing", id, "報告者 " + id, id + "@example.edu");
            jdbc.update("insert into presenter(presenter_id,week,present_order) values (?,?,?)", id, week, i);
        }
    }
    void ballot(String id, int week, String best, String worst) {
        jdbc.update("insert into form_submission(reviewer_id,week,best_presenter_id,worst_presenter_id,submission_date_time) values (?,?,?,?, '2026-12-14T10:00:00+08:00')", id, week, best, worst);
    }
    void absence(String id, int week, boolean leave) {
        jdbc.update("insert into absence(student_id,week,leave) values (?,?,?)", id, week, leave);
    }
    ReviewerGradeEntity reviewerGrade(String id, int week) { return reviewerGrades.findById(new ReviewerWeekId(id, week)).orElseThrow(); }
    Double presenterGrade(String id, int week) { return presenterGrades.findById(new PresenterWeekId(id, week)).orElseThrow().getGrade(); }
    List<Map<String, Object>> reviewerSnapshot(int week) {
        return jdbc.queryForList("select reviewer_id,week,support_a,support_c,grade from reviewer_grade where week=? order by reviewer_id", week);
    }
    List<Map<String, Object>> presenterSnapshot(int week) {
        return jdbc.queryForList("select presenter_id,week,grade from presenter_grade where week=? order by presenter_id", week);
    }
    void problem(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(AccountProblem.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test void fullVotingConcludeMatchesPureCalculatorsAndRepeatsWithoutDuplicates() {
        var expected = support.calculate(List.of("P1", "P2", "P3"), submissions.findAllByWeekOrderByReviewerIdAsc(14).stream()
                .map(b -> new ReviewerSupportCalculator.Ballot(b.getReviewerId(), new VotingChoices(b.getBestPresenterId(), b.getWorstPresenterId()))).toList());
        var result = grading.conclude(14);
        assertThat(result.mode().name()).isEqualTo("VOTING");
        assertThat(result.reviewerAbsencesCreated()).isZero();
        assertThat(result.reviewerGradeRowsWritten()).isEqualTo(61);
        assertThat(result.presenterGradeRowsWritten()).isEqualTo(3);
        for (var row : expected) {
            var actual = reviewerGrade(row.reviewerId(), 14);
            assertThat(actual.getSupportA()).isEqualTo(row.supportA());
            assertThat(actual.getSupportC()).isEqualTo(row.supportC());
            assertThat(actual.getGrade()).isEqualTo(row.grade());
        }
        assertThat(reviewerGrade(id(60), 14).getGrade()).isEqualTo(60);
        assertThat(presenterGrade("P1", 14)).isEqualTo(100);
        assertThat(presenterGrade("P2", 14)).isEqualTo(70);
        assertThat(presenterGrade("P3", 14)).isEqualTo(85);
        var before = reviewerSnapshot(14);
        var presenters = presenterSnapshot(14);
        assertThat(grading.conclude(14)).isEqualTo(result);
        assertThat(reviewerSnapshot(14)).isEqualTo(before);
        assertThat(presenterSnapshot(14)).isEqualTo(presenters);
        assertThat(absences.count()).isZero();
    }

    @Test void lateConclusionRecomputesHistoricalGradesWithoutRestoringCurrentEligibility() {
        reviewer("late");
        schedule(15, 1);
        grading.conclude(14);
        grading.conclude(15);
        var laterGrades = reviewerSnapshot(15);
        assertThat(reviewerGrade("late", 15).getGrade()).isEqualTo(0);
        assertThat(reviewers.findById("late").orElseThrow().getIsQualified()).isFalse();

        grading.conclude(14);
        assertThat(reviewerGrade("late", 14).getGrade()).isEqualTo(75);
        assertThat(reviewerSnapshot(15)).isEqualTo(laterGrades);
        assertThat(reviewers.findById("late").orElseThrow().getIsQualified()).isFalse();

        grading.approveLeave("late", 14);
        assertThat(reviewerGrade("late", 14).getGrade()).isNull();
        assertThat(reviewerSnapshot(15)).isEqualTo(laterGrades);
        assertThat(reviewers.findById("late").orElseThrow().getIsQualified()).isTrue();
    }

    @Test void directReviewerPrecedenceAndEligiblePeerPopulationAreAppliedBeforeSupport() {
        reviewer("first");
        reviewer("second"); absence("second", 13, false);
        reviewer("approved"); absence("approved", 14, true);
        reviewer("still-disqualified"); absence("still-disqualified", 12, false);
        absence("still-disqualified", 13, false); absence("still-disqualified", 14, true);
        absence(id(0), 13, false); absence(id(0), 15, false);
        var expectedSupport = support.calculate(List.of("P1", "P2", "P3"), submissions.findAllByWeekOrderByReviewerIdAsc(14).stream()
                .map(b -> new ReviewerSupportCalculator.Ballot(b.getReviewerId(), new VotingChoices(b.getBestPresenterId(), b.getWorstPresenterId()))).toList());
        var result = grading.conclude(14);
        assertThat(result.reviewerAbsencesCreated()).isEqualTo(2);
        assertThat(reviewerGrade("first", 14).getGrade()).isEqualTo(75);
        assertThat(reviewerGrade("second", 14).getGrade()).isEqualTo(0);
        assertThat(reviewers.findById("second").orElseThrow().getIsQualified()).isFalse();
        assertThat(reviewerGrade("approved", 14).getGrade()).isNull();
        assertThat(reviewerGrade("still-disqualified", 14).getGrade()).isEqualTo(0);
        for (String id : List.of("first", "second", "approved", "still-disqualified")) {
            assertThat(reviewerGrade(id, 14).getSupportA()).isNull();
            assertThat(reviewerGrade(id, 14).getSupportC()).isNull();
        }
        for (var expected : expectedSupport) assertThat(reviewerGrade(expected.reviewerId(), 14).getSupportA()).isEqualTo(expected.supportA());
        assertThat(absences.existsById(new StudentWeekId(id(0), 14))).isFalse();
        assertThat(reviewers.findById(id(0)).orElseThrow().getIsQualified()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from student where class_type", Integer.class)).isEqualTo(65);
    }

    @Test void commonPresenterShiftIsStoredUnroundedAndAbsentPresentersKeepDirectGrades() {
        jdbc.update("delete from form_submission where reviewer_id=?", id(60));
        jdbc.update("delete from reviewer where reviewer_id=?", id(60));
        jdbc.update("delete from student where student_id=?", id(60));
        jdbc.update("delete from form_submission where week=14");
        String[][] pairs = {{"P1","P2"},{"P1","P2"},{"P2","P1"},{"P2","P1"},{"P1","P3"}};
        for (int i = 0; i < 60; i++) ballot(id(i), 14, pairs[i % 5][0], pairs[i % 5][1]);
        schedule(15, 4); // Another week's presenter must not enter week 14.
        jdbc.update("insert into presenter(presenter_id,week,present_order) values ('P4',14,4)");
        absence("P4", 14, false);
        grading.conclude(14);
        assertThat(reviewerGrades.findAllByWeekOrderByReviewerIdAsc(14)).allMatch(r -> r.getGrade() == 100.0);
        assertThat(presenterGrade("P1", 14)).isEqualTo(90);
        assertThat(presenterGrade("P2", 14)).isEqualTo(87);
        assertThat(presenterGrade("P3", 14)).isEqualTo(84);
        assertThat(presenterGrades.findAllByWeek(15)).isEmpty();
        assertThat(presenterGrade("P4", 14)).isEqualTo(0);
        grading.recalculatePresenters(14);
        assertThat(presenterGrade("P4", 14)).isEqualTo(0);
        assertThat(presenterGrade("P1", 14)).isEqualTo(90);
    }

    @Test void rollCallUsesDirect100NullSupportsAndDisqualificationPrecedesLeave() {
        absence("P2", 14, false); absence("P3", 14, true);
        jdbc.update("update form_submission set best_presenter_id=null,worst_presenter_id=null where week=14");
        absence(id(0), 12, false); absence(id(0), 13, false);
        reviewer("unexcused"); reviewer("leave"); absence("leave", 14, true);
        var result = grading.conclude(14);
        assertThat(result.mode().name()).isEqualTo("ROLL_CALL");
        assertThat(reviewerGrade(id(0), 14).getGrade()).isEqualTo(0);
        assertThat(reviewerGrade(id(1), 14).getGrade()).isEqualTo(100);
        assertThat(reviewerGrade("unexcused", 14).getGrade()).isEqualTo(75);
        assertThat(reviewerGrade("leave", 14).getGrade()).isNull();
        assertThat(reviewerGrades.findAllByWeekOrderByReviewerIdAsc(14)).allMatch(r -> r.getSupportA() == null && r.getSupportC() == null);
        assertThat(presenterGrade("P1", 14)).isEqualTo(100);
        assertThat(presenterGrade("P2", 14)).isEqualTo(0);
        assertThat(presenterGrade("P3", 14)).isNull();
        problem(() -> grading.overrideReviewer(id(1), 14), "OVERRIDE_NOT_ELIGIBLE");
    }

    @Test void noClassWritesAbsentPresenterZeroOrNullWithoutReviewerProcessing() {
        absence("P1", 14, false); absence("P2", 14, true); absence("P3", 14, false);
        jdbc.update("delete from form_submission where week=14");
        var result = grading.conclude(14);
        assertThat(result.mode().name()).isEqualTo("NO_CLASS");
        assertThat(result.reviewerAbsencesCreated()).isZero();
        assertThat(result.reviewerGradeRowsWritten()).isZero();
        assertThat(result.presenterGradeRowsWritten()).isEqualTo(3);
        assertThat(reviewerGrades.count()).isZero();
        assertThat(absences.count()).isEqualTo(3);
        assertThat(presenterGrade("P1", 14)).isEqualTo(0);
        assertThat(presenterGrade("P2", 14)).isNull();
        assertThat(presenterGrade("P3", 14)).isEqualTo(0);
        assertThat(grading.recalculatePresenters(14).presenterGradeRowsWritten()).isEqualTo(3);
    }

    @Test void weekWithNoScheduleCreatesNothing() {
        var result = grading.conclude(15);
        assertThat(result.mode().name()).isEqualTo("NO_CLASS");
        assertThat(result.reviewerGradeRowsWritten()).isZero();
        assertThat(result.presenterGradeRowsWritten()).isZero();
        assertThat(grading.recalculatePresenters(15).presenterGradeRowsWritten()).isZero();
        assertThat(absences.count()).isZero();
        assertThat(reviewerGrades.count()).isZero();
        assertThat(presenterGrades.count()).isZero();
    }

    @Test void validOverridePreservesSupportsRecalculatesEntireGroupAndRetriesAsNoOp() {
        grading.conclude(14);
        var snapshot = reviewerSnapshot(14);
        var before = reviewerGrade(id(60), 14);
        var result = grading.overrideReviewer(id(60), 14);
        assertThat(result.presenterGradesRecalculated()).isEqualTo(3);
        assertThat(result.reviewerGrade().grade()).isEqualTo(100);
        assertThat(result.reviewerGrade().supportA()).isEqualTo(before.getSupportA());
        assertThat(result.reviewerGrade().supportC()).isEqualTo(before.getSupportC());
        assertThat(presenterGrade("P1", 14)).isCloseTo(6070.0 / 61, offset(1e-12));
        assertThat(presenterGrade("P2", 14)).isCloseTo(4300.0 / 61, offset(1e-12));
        assertThat(presenterGrade("P3", 14)).isEqualTo(85);
        assertThat(reviewerSnapshot(14).subList(0, 60)).isEqualTo(snapshot.subList(0, 60));
        var presenters = presenterSnapshot(14);
        assertThat(grading.overrideReviewer(id(60), 14).presenterGradesRecalculated()).isZero();
        assertThat(presenterSnapshot(14)).isEqualTo(presenters);
        assertThat(grading.overrideReviewer(id(0), 14).presenterGradesRecalculated()).isZero();
        var afterOverride = reviewerSnapshot(14);
        grading.recalculatePresenters(14);
        assertThat(reviewerSnapshot(14)).isEqualTo(afterOverride);
        assertThat(presenterSnapshot(14)).isEqualTo(presenters);
    }

    @ParameterizedTest @ValueSource(doubles = {0, 75})
    void overrideRejectsNonSupportGrades(double value) {
        grading.conclude(14);
        jdbc.update("update reviewer_grade set grade=?,support_a=null,support_c=null where reviewer_id=? and week=14", value, id(60));
        var before = presenterSnapshot(14);
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        assertThat(presenterSnapshot(14)).isEqualTo(before);
    }

    @Test void overrideRejectsNullAbsentDisqualifiedMissingBallotAndMissingSupports() {
        grading.conclude(14);
        jdbc.update("update reviewer_grade set grade=null where reviewer_id=? and week=14", id(60));
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        jdbc.update("update reviewer_grade set grade=60 where reviewer_id=? and week=14", id(60));
        absence(id(60), 14, true);
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        jdbc.update("delete from absence where student_id=? and week=14", id(60));
        jdbc.update("update reviewer set is_qualified=false where reviewer_id=?", id(60));
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        jdbc.update("update reviewer set is_qualified=true where reviewer_id=?", id(60));
        jdbc.update("delete from form_submission where reviewer_id=? and week=14", id(60));
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        ballot(id(60), 14, "P2", "P1");
        jdbc.update("update reviewer_grade set support_a=null where reviewer_id=? and week=14", id(60));
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        problem(() -> grading.overrideReviewer("missing", 14), "NOT_FOUND");
    }

    @Test void votingPresenterRecalculationBeforeReviewerGradesReturnsNotReadyWithoutAttendance() {
        problem(() -> grading.recalculatePresenters(14), "GRADING_NOT_READY");
        assertThat(absences.count()).isZero();
        assertThat(reviewerGrades.count()).isZero();
        assertThat(presenterGrades.count()).isZero();
    }

    @Test void partialReviewerGradesDoNotSilentlyConcludeOrChangePresenterResults() {
        reviewerGrades.saveAndFlush(ReviewerGradeEntity.builder().reviewerId(id(0)).week(14).grade(100.0).supportA(1.0).supportC(1.0).build());
        problem(() -> grading.recalculatePresenters(14), "GRADING_NOT_READY");
        assertThat(reviewerGrades.count()).isEqualTo(1);
        assertThat(absences.count()).isZero();
        assertThat(presenterGrades.count()).isZero();
    }

    @Test void missingEligibleCohortFailsWithoutCommittingDetectedAbsencesOrFallbackGrades() {
        jdbc.update("delete from form_submission where week=14");
        assertThatThrownBy(() -> grading.conclude(14)).isInstanceOf(IllegalArgumentException.class);
        assertThat(absences.count()).isZero();
        assertThat(reviewerGrades.count()).isZero();
        assertThat(presenterGrades.count()).isZero();
    }

    @Test void overrideRejectsInconsistentSupportBased60AndAnotherWeekCannotSupplyItsGrade() {
        grading.conclude(14);
        jdbc.update("update reviewer_grade set support_a=0.9,support_c=0.9 where reviewer_id=? and week=14", id(60));
        problem(() -> grading.overrideReviewer(id(60), 14), "OVERRIDE_NOT_ELIGIBLE");
        problem(() -> grading.overrideReviewer(id(60), 15), "NOT_FOUND");
        assertThat(reviewerGrade(id(60), 14).getGrade()).isEqualTo(60);
    }

    @Test void presenterLeaveBeforeGradingCreatesNoGradeAndLaterConclusionAppliesNull() {
        absence("P3", 14, false);
        var leave = grading.approveLeave("P3", 14);
        assertThat(leave.presenterGrade()).isNull();
        assertThat(presenterGrades.count()).isZero();
        grading.conclude(14);
        assertThat(presenterGrade("P3", 14)).isNull();
    }

    @Test void commitTimeFailureIsReportedAfterRollback() {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(com.isslab.se_form_backend.audit.WorkflowErrorReporter.class);
        var sink = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        sink.start(); logger.addAppender(sink);
        jdbc.execute("CREATE FUNCTION reject_t09_commit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic deferred commit failure'; END $$");
        jdbc.execute("CREATE CONSTRAINT TRIGGER reject_t09_commit AFTER INSERT ON presenter_grade DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reject_t09_commit()");
        try {
            assertThatThrownBy(() -> grading.conclude(14)).isInstanceOf(RuntimeException.class);
            assertThat(reviewerGrades.count()).isZero();
            assertThat(presenterGrades.count()).isZero();
            assertThat(sink.list).hasSize(1);
            assertThat(sink.list.getFirst().getFormattedMessage()).contains("operation=conclude", "week=14", "code=INTERNAL_ERROR");
        } finally {
            jdbc.execute("DROP TRIGGER reject_t09_commit ON presenter_grade"); jdbc.execute("DROP FUNCTION reject_t09_commit()");
            logger.detachAppender(sink); sink.stop();
        }
    }

    @Test void leaveApprovalUpdatesOnlyExistingDirectGradeAndRestoresQualification() {
        reviewer("absent"); absence("absent", 13, false);
        grading.conclude(14);
        assertThat(reviewerGrade("absent", 14).getGrade()).isEqualTo(0);
        var before = reviewerSnapshot(14).stream().filter(r -> !r.get("reviewer_id").equals("absent")).toList();
        var presenters = presenterSnapshot(14);
        var approval = grading.approveLeave("absent", 14);
        assertThat(approval.absence().leave()).isTrue();
        assertThat(approval.reviewer().isQualified()).isTrue();
        assertThat(approval.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
        assertThat(approval.reviewerGrade().grade()).isNull();
        assertThat(approval.reviewerGrade().supportA()).isNull();
        assertThat(approval.presenterGrade()).isNull();
        assertThat(grading.approveLeave("absent", 14)).isEqualTo(approval);
        assertThat(presenterSnapshot(14)).isEqualTo(presenters);
        assertThat(reviewerSnapshot(14).stream().filter(r -> !r.get("reviewer_id").equals("absent")).toList()).isEqualTo(before);
    }

    @Test void leaveWhileStillDisqualifiedKeepsZeroAndBeforeGradingDoesNotInventRows() {
        reviewer("absent"); absence("absent", 12, false); absence("absent", 13, false); absence("absent", 14, false);
        assertThat(grading.approveLeave("absent", 14).reviewerGrade()).isNull();
        assertThat(reviewerGrades.count()).isZero();
        grading.conclude(14);
        var result = grading.approveLeave("absent", 14);
        assertThat(result.reviewer().isQualified()).isFalse();
        assertThat(result.reviewerGrade().grade()).isEqualTo(0);
        assertThat(result.reviewerGrade().supportA()).isNull();
        problem(() -> grading.approveLeave(id(1), 14), "NOT_FOUND");
    }

    @Test void presenterLeaveChangesExistingZeroToNullButDoesNotReincludePresenter() {
        absence("P3", 14, false);
        grading.conclude(14);
        assertThat(presenterGrade("P3", 14)).isEqualTo(0);
        var result = grading.approveLeave("P3", 14);
        assertThat(result.reviewer()).isNull();
        assertThat(result.presenterGrade().grade()).isNull();
        assertThat(grading.recalculatePresenters(14).mode().name()).isEqualTo("VOTING");
        assertThat(presenterGrade("P1", 14)).isEqualTo(100);
    }

    void rejectPresenterWrites() { rejectPresenterWrites("P3"); }
    void rejectPresenterWrites(String presenter) {
        assertThat(presenter).isIn("P1", "P3");
        jdbc.execute("CREATE FUNCTION reject_t09_grade() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.presenter_id='" + presenter + "' THEN RAISE EXCEPTION 'synthetic grading failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_t09 BEFORE INSERT OR UPDATE ON presenter_grade FOR EACH ROW EXECUTE FUNCTION reject_t09_grade()");
    }
    void allowPresenterWrites() {
        jdbc.execute("DROP TRIGGER reject_t09 ON presenter_grade");
        jdbc.execute("DROP FUNCTION reject_t09_grade()");
    }

    @Test void presenterFailureRollsBackAttendanceQualificationAndAllGrades() {
        reviewer("second"); absence("second", 13, false);
        rejectPresenterWrites();
        try {
            assertThatThrownBy(() -> grading.conclude(14)).isInstanceOf(RuntimeException.class);
            assertThat(reviewerGrades.count()).isZero();
            assertThat(presenterGrades.count()).isZero();
            assertThat(absences.count()).isEqualTo(1);
            assertThat(reviewers.findById("second").orElseThrow().getIsQualified()).isTrue();
        } finally { allowPresenterWrites(); }
    }

    @Test void overrideFailureLeavesStoredResultsUnchanged() {
        grading.conclude(14);
        var beforeReviewers = reviewerSnapshot(14); var beforePresenters = presenterSnapshot(14);
        rejectPresenterWrites("P1");
        try {
            assertThatThrownBy(() -> grading.overrideReviewer(id(60), 14)).isInstanceOf(RuntimeException.class);
            assertThat(reviewerSnapshot(14)).isEqualTo(beforeReviewers);
            assertThat(presenterSnapshot(14)).isEqualTo(beforePresenters);
        } finally { allowPresenterWrites(); }
    }

    @Test void recalculationFailureLeavesReviewerResultsAndExistingPresentersUnchanged() {
        grading.conclude(14);
        jdbc.update("delete from presenter_grade where presenter_id='P1' and week=14");
        var beforeReviewers = reviewerSnapshot(14); var beforePresenters = presenterSnapshot(14);
        rejectPresenterWrites("P1");
        try {
            assertThatThrownBy(() -> grading.recalculatePresenters(14)).isInstanceOf(RuntimeException.class);
            assertThat(reviewerSnapshot(14)).isEqualTo(beforeReviewers);
            assertThat(presenterSnapshot(14)).isEqualTo(beforePresenters);
        } finally { allowPresenterWrites(); }
    }

    @Test void leaveGradeWriteFailureRollsBackApprovedFlagAndQualification() {
        reviewer("absent"); absence("absent", 13, false); grading.conclude(14);
        jdbc.execute("CREATE FUNCTION reject_t09_leave() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic leave failure'; END $$");
        jdbc.execute("CREATE TRIGGER reject_t09_leave BEFORE UPDATE ON reviewer_grade FOR EACH ROW EXECUTE FUNCTION reject_t09_leave()");
        try {
            assertThatThrownBy(() -> grading.approveLeave("absent", 14)).isInstanceOf(RuntimeException.class);
            assertThat(absences.findById(new StudentWeekId("absent", 14)).orElseThrow().getLeave()).isFalse();
            assertThat(reviewers.findById("absent").orElseThrow().getIsQualified()).isFalse();
            assertThat(reviewerGrade("absent", 14).getGrade()).isEqualTo(0);
        } finally {
            jdbc.execute("DROP TRIGGER reject_t09_leave ON reviewer_grade"); jdbc.execute("DROP FUNCTION reject_t09_leave()");
        }
    }

    @Test void independentWeeksAndConcurrentRepeatedConclusionHaveNoSharedCalculationState() throws Exception {
        schedule(15, 2);
        for (int i = 0; i < 61; i++) ballot(id(i), 15, "P2", "P1");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> grading.conclude(14));
            var b = executor.submit(() -> grading.conclude(15));
            assertThat(a.get(20, TimeUnit.SECONDS).reviewerGradeRowsWritten()).isEqualTo(61);
            assertThat(b.get(20, TimeUnit.SECONDS).reviewerGradeRowsWritten()).isEqualTo(61);
        }
        assertThat(presenterGrade("P1", 14)).isEqualTo(100);
        assertThat(presenterGrade("P1", 15)).isEqualTo(70);
        assertThat(presenterGrade("P2", 15)).isEqualTo(100);
        assertThat(reviewerGrade(id(60), 14).getGrade()).isEqualTo(60);
        assertThat(reviewerGrade(id(60), 15).getGrade()).isEqualTo(100);
        assertThat(reviewerGrades.count()).isEqualTo(122);
        assertThat(presenterGrades.count()).isEqualTo(5);
    }
}

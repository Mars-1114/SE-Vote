package com.isslab.se_form_backend.attendance;

import com.isslab.se_form_backend.persistence.entity.id.StudentWeekId;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.security.JwtUtil;
import com.isslab.se_form_backend.service.impl.AttendanceService;
import com.isslab.se_form_backend.service.impl.ClassParticipationService;
import com.isslab.se_form_backend.web.account.AccountProblem;
import com.isslab.se_form_backend.web.attendance.AttendanceResults.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real PostgreSQL workflows, HTTP authorization and the T05 ballot flow; no private YAML. */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/application-example.yaml",
        "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false", "spring.sql.init.mode=never",
        "spring.jpa.open-in-view=false", "admin.username=t06-admin", "admin.password=t06-admin-only",
        "jwt.secretKey=t06-integration-test-key-at-least-32-bytes"
})
@AutoConfigureMockMvc
class AttendanceIT {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws Exception {
        String url = required("test.database.url"), user = required("test.database.username"), password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA t06_attendance");
            connection.setSchema("t06_attendance");
            statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
        }
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=t06_attendance");
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
    }

    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Supply isolated test property " + key);
        return value;
    }

    @Autowired MockMvc mvc;
    @Autowired AttendanceService attendance;
    @Autowired AbsenceRepository absences;
    @Autowired ReviewerRepository reviewers;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtUtil jwt;
    @Autowired PasswordEncoder encoder;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean ClassParticipationService participation;
    String admin;
    String token;

    @BeforeEach
    void fixtures() {
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("t06_attendance");
        jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
        for (String id : List.of("R01", "R02")) {
            student(id, true);
            jdbc.update("insert into reviewer(reviewer_id,password_hashed,is_qualified) values (?, ?, true)", id, encoder.encode("000000"));
        }
        student("P01", false);
        student("P02", false);
        schedule(14, 2);
        admin = jwt.generateAdminToken("t06-admin");
        token = jwt.generateToken("R01");
    }

    void student(String id, boolean daytime) {
        jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,?,?)", id, "姓名 " + id, daytime, id + "@example.edu");
    }

    void schedule(int week, int count) {
        for (int i = 1; i <= count; i++) {
            String id = "P0" + i;
            if (jdbc.queryForObject("select count(*) from student where student_id=?", Integer.class, id) == 0) student(id, false);
            jdbc.update("insert into presenter(presenter_id,week,present_order) values (?,?,?)", id, week, i);
        }
    }

    void absence(String id, int week, boolean leave) {
        jdbc.update("insert into absence(student_id,week,leave) values (?,?,?)", id, week, leave);
    }

    void submit(String id, int week) throws Exception {
        mvc.perform(put("/api/weeks/" + week + "/submission").header("Authorization", "Bearer " + jwt.generateToken(id))
                .contentType("application/json").content("{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\"}"))
                .andExpect(status().isOk());
    }

    ResultActions mark(String id, String week, String bearer) throws Exception {
        return mvc.perform(put("/api/weeks/" + week + "/presenters/" + id + "/absence").header("Authorization", "Bearer " + bearer));
    }

    ReviewerAttendance result(AttendancePass pass, String id) {
        return pass.reviewers().stream().filter(row -> row.reviewer().reviewerId().equals(id)).findFirst().orElseThrow();
    }

    void noGrades() {
        assertThat(jdbc.queryForObject("select count(*) from reviewer_grade", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from presenter_grade", Integer.class)).isZero();
    }

    @Test
    void presenterAbsenceIsRepeatSafeAndCannotRevokeApprovedLeave() throws Exception {
        mark("P01", "14", admin).andExpect(status().isOk())
                .andExpect(content().json("{\"studentId\":\"P01\",\"week\":14,\"leave\":false}"));
        mark("P01", "14", admin).andExpect(status().isOk()).andExpect(jsonPath("$.leave").value(false));
        assertThat(attendance.approveLeave("P01", 14).reviewer()).isNull();
        mark("P01", "14", admin).andExpect(status().isOk()).andExpect(jsonPath("$.leave").value(true));
        assertThat(absences.count()).isEqualTo(1);
        noGrades();
    }

    @Test
    void onlyScheduledPresenterInThatWeekCanBeMarkedAbsent() throws Exception {
        for (String id : List.of("missing", "R01")) {
            mark(id, "14", admin).andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        }
        mark("P01", "15", admin).andExpect(status().isNotFound());
        jdbc.update("insert into presenter(presenter_id,week,present_order) values ('R01',14,3)");
        mark("R01", "14", admin).andExpect(status().isNotFound());
        assertThat(absences.count()).isZero();
    }

    @Test
    void presenterAbsenceChangesModesAndApprovedLeaveDoesNotRestoreParticipation() throws Exception {
        schedule(15, 3);
        absence("P01", 13, false);
        mvc.perform(get("/api/weeks/15/context").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.presenters.length()").value(3));
        mark("P03", "15", admin).andExpect(status().isOk());
        mark("P02", "15", admin).andExpect(status().isOk());
        attendance.approveLeave("P02", 15);
        mvc.perform(get("/api/weeks/15/context").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ROLL_CALL"))
                .andExpect(jsonPath("$.presenters[0].presenterId").value("P01"));
        mark("P01", "15", admin).andExpect(status().isOk());
        assertThat(attendance.recordReviewerAttendance(15).mode().name()).isEqualTo("NO_CLASS");
        assertThat(absences.count()).isEqualTo(4);
        noGrades();
    }

    @Test
    void firstCurrentAbsenceKeepsQualificationAndExposesFuture75Condition() throws Exception {
        submit("R02", 14);
        String hash = reviewers.findById("R01").orElseThrow().getPasswordHashed();
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(pass.reviewerAbsencesCreated()).isEqualTo(1);
        var absent = result(pass, "R01");
        assertThat(absent.reviewer().isQualified()).isTrue();
        assertThat(absent.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
        assertThat(absent.absence().leave()).isFalse();
        assertThat(absent.absence().week()).isEqualTo(14);
        assertThat(result(pass, "R02").absence()).isNull();
        assertThat(reviewers.findById("R01").orElseThrow().getPasswordHashed()).isEqualTo(hash);
        assertThat(jdbc.queryForObject("select count(*) from student", Integer.class)).isEqualTo(4);
        noGrades();
    }

    @Test
    void secondAbsenceDisqualifiesBeforeGradesAndStaleTokenCannotSubmit() throws Exception {
        absence("R01", 13, false);
        submit("R02", 14);
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(result(pass, "R01").reviewer().isQualified()).isFalse();
        assertThat(result(pass, "R01").reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(2);
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isFalse();
        mvc.perform(get("/api/weeks/14/context").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canSubmit").value(false));
        mvc.perform(put("/api/weeks/14/submission").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("REVIEWER_DISQUALIFIED"));
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"username\":\"R01\",\"password\":\"000000\"}"))
                .andExpect(status().isOk());
        noGrades();
    }

    @Test
    void repeatedAttendanceCreatesNoDuplicatesAndPreservesApprovedLeave() {
        absence("R01", 13, false);
        absence("R01", 14, true);
        assertThat(attendance.recordReviewerAttendance(14).reviewerAbsencesCreated()).isEqualTo(1);
        for (int i = 0; i < 3; i++) {
            var repeated = attendance.recordReviewerAttendance(14);
            assertThat(repeated.reviewerAbsencesCreated()).isZero();
            assertThat(result(repeated, "R01").absence().leave()).isTrue();
            assertThat(result(repeated, "R01").reviewer().isQualified()).isTrue();
            assertThat(result(repeated, "R01").reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
        }
        assertThat(absences.count()).isEqualTo(3);
        noGrades();
    }

    @Test
    void pastAbsenceDoesNotMakePresentReviewerAbsentAndFutureAbsenceDoesNotCount() throws Exception {
        absence("R01", 13, false);
        absence("R01", 15, false);
        submit("R01", 14);
        submit("R02", 14);
        var pass = attendance.recordReviewerAttendance(14);
        var present = result(pass, "R01");
        assertThat(pass.reviewerAbsencesCreated()).isZero();
        assertThat(present.absence()).isNull();
        assertThat(present.reviewer().isQualified()).isTrue();
        assertThat(present.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
        assertThat(absences.existsById(new StudentWeekId("R01", 14))).isFalse();
    }

    @Test
    void otherWeekSubmissionDoesNotPreventCurrentAbsence() throws Exception {
        schedule(13, 2);
        submit("R01", 13);
        submit("R02", 14);
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(result(pass, "R01").absence().week()).isEqualTo(14);
        assertThat(result(pass, "R02").absence()).isNull();
        assertThat(absences.count()).isEqualTo(1);
    }

    @Test
    void alreadyDisqualifiedReviewersRemainInRosterAndGetCurrentAbsenceRecorded() {
        absence("R01", 12, false);
        absence("R01", 13, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(result(pass, "R01").reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(3);
        assertThat(result(pass, "R01").reviewer().isQualified()).isFalse();
        assertThat(result(pass, "R01").absence().week()).isEqualTo(14);
        assertThat(reviewers.count()).isEqualTo(2);
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void cancelledClassSkipsReviewerDetectionAndQualificationChanges(boolean allPresentersAbsent) {
        if (allPresentersAbsent) {
            absence("P01", 14, true);
            absence("P02", 14, false);
        } else {
            jdbc.update("delete from presenter where week=14");
        }
        absence("R01", 13, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        long before = absences.count();
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(pass.mode().name()).isEqualTo("NO_CLASS");
        assertThat(pass.reviewerAbsencesCreated()).isZero();
        assertThat(pass.reviewers()).isEmpty();
        assertThat(absences.count()).isEqualTo(before);
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isFalse();
        noGrades();
    }

    @Test
    void rollCallSubmissionCountsAsAttendance() throws Exception {
        mark("P02", "14", admin).andExpect(status().isOk());
        mvc.perform(put("/api/weeks/14/submission").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{\"bestPresenterId\":null,\"worstPresenterId\":null,\"comment\":\"在場\"}"))
                .andExpect(status().isOk());
        var pass = attendance.recordReviewerAttendance(14);
        assertThat(pass.mode().name()).isEqualTo("ROLL_CALL");
        assertThat(result(pass, "R01").absence()).isNull();
        assertThat(result(pass, "R02").absence().leave()).isFalse();
        noGrades();
    }

    @Test
    void leaveRestoresQualificationFromTwoToOneAndRepeatsAreIdempotent() throws Exception {
        absence("R01", 13, false);
        submit("R02", 14);
        attendance.recordReviewerAttendance(14);
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isFalse();
        for (int i = 0; i < 3; i++) {
            var approval = attendance.approveLeave("R01", 14);
            assertThat(approval.absence().leave()).isTrue();
            assertThat(approval.reviewer().isQualified()).isTrue();
            assertThat(approval.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
        }
        assertThat(absences.count()).isEqualTo(2);
        assertThat(attendance.recordReviewerAttendance(14).reviewerAbsencesCreated()).isZero();
        assertThat(absences.findById(new StudentWeekId("R01", 14)).orElseThrow().getLeave()).isTrue();
        schedule(15, 2);
        // The already-issued token reads restored qualification in a later week.
        mvc.perform(get("/api/weeks/15/context").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canSubmit").value(true));
        submit("R01", 15);
        noGrades();
    }

    @Test
    void approvedLeaveDoesNotRestoreQualificationWhenTwoUnexcusedAbsencesRemain() {
        absence("R01", 11, false);
        absence("R01", 12, false);
        absence("R01", 14, false);
        absence("R01", 15, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        var approval = attendance.approveLeave("R01", 14);
        assertThat(approval.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(2);
        assertThat(approval.reviewer().isQualified()).isFalse();
        assertThat(attendance.approveLeave("R01", 14)).isEqualTo(approval);
    }

    @Test
    void leaveRequiresExistingSameWeekAbsenceAndDoesNotCreateOne() {
        absence("R01", 13, false);
        for (String id : List.of("R01", "P01", "missing")) {
            assertThatThrownBy(() -> attendance.approveLeave(id, 14))
                    .isInstanceOfSatisfying(AccountProblem.class, ex -> assertThat(ex.code()).isEqualTo("NOT_FOUND"));
        }
        assertThat(absences.count()).isEqualTo(1);
        assertThat(absences.findById(new StudentWeekId("R01", 13)).orElseThrow().getLeave()).isFalse();
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isTrue();
    }

    @Test
    void leaveServiceLeavesExistingGradesForT09Orchestrator() {
        absence("R01", 13, false);
        absence("R01", 14, false);
        absence("P01", 14, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        jdbc.update("insert into reviewer_grade(reviewer_id,week,grade) values ('R01',14,0)");
        jdbc.update("insert into presenter_grade(presenter_id,week,grade) values ('P01',14,0)");
        assertThat(attendance.approveLeave("R01", 14).reviewer().isQualified()).isTrue();
        assertThat(attendance.approveLeave("P01", 14).reviewer()).isNull();
        assertThat(jdbc.queryForObject("select grade from reviewer_grade", Double.class)).isEqualTo(0);
        assertThat(jdbc.queryForObject("select grade from presenter_grade", Double.class)).isEqualTo(0);
        assertThat(jdbc.queryForObject("select count(*) from reviewer_grade", Integer.class)).isEqualTo(1);
    }

    @Test
    void attendanceAcrossWeeksCreatesCompositeRowsAndSecondWeekDisqualification() throws Exception {
        schedule(15, 2);
        submit("R02", 14);
        submit("R02", 15);
        assertThat(result(attendance.recordReviewerAttendance(14), "R01").reviewer().isQualified()).isTrue();
        var second = result(attendance.recordReviewerAttendance(15), "R01");
        assertThat(second.reviewer().isQualified()).isFalse();
        assertThat(second.absence().week()).isEqualTo(15);
        assertThat(absences.existsById(new StudentWeekId("R01", 14))).isTrue();
        assertThat(absences.existsById(new StudentWeekId("R01", 15))).isTrue();
        assertThat(absences.count()).isEqualTo(2);
    }

    @Test
    void absenceListIsSortedWeekScopedAndDoesNotChangeQualification() throws Exception {
        absence("R02", 14, true);
        absence("R01", 14, false);
        absence("P01", 14, false);
        absence("P02", 13, false);
        mvc.perform(get("/api/weeks/14/absences").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.week").value(14))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].studentId").value("P01"))
                .andExpect(jsonPath("$.items[1].studentId").value("R01"))
                .andExpect(jsonPath("$.items[2].studentId").value("R02"))
                .andExpect(jsonPath("$.items[2].leave").value(true));
        mvc.perform(get("/api/weeks/15/absences").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isTrue();
        noGrades();
    }

    @Test
    void attendanceApisAreAdminOnlyAndRejectBodiesForPresenterAbsence() throws Exception {
        mvc.perform(get("/api/weeks/14/absences")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        mvc.perform(put("/api/weeks/14/presenters/P01/absence")).andExpect(status().isUnauthorized());
        mark("P01", "14", token).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mvc.perform(get("/api/weeks/14/absences").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(put("/api/weeks/14/presenters/P01/absence").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content("{\"leave\":false}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        assertThat(absences.count()).isZero();
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "+1", "1.5", "1e2", "abc", "2147483648"})
    void attendanceApisValidateWeekSyntax(String week) throws Exception {
        mark("P01", week, admin).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/weeks/" + week + "/absences").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        assertThat(absences.count()).isZero();
    }

    @Test
    void attendanceServiceRejectsInvalidWeeksWithoutMutation() {
        assertThatThrownBy(() -> attendance.recordReviewerAttendance(0)).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(() -> attendance.approveLeave("R01", -1)).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(() -> attendance.recordPresenterAbsence("P01", -1)).isInstanceOf(AccountProblem.class);
        assertThat(absences.count()).isZero();
    }

    private <T> List<T> concurrently(Callable<T> first, Callable<T> second) throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = executor.submit(() -> { start.await(); return first.call(); });
            var b = executor.submit(() -> { start.await(); return second.call(); });
            start.countDown();
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
        }
    }

    @Test
    void concurrentPresenterAbsencesInsertOnceAndPreserveLeave() throws Exception {
        var records = concurrently(() -> attendance.recordPresenterAbsence("P01", 14), () -> attendance.recordPresenterAbsence("P01", 14));
        assertThat(records).allMatch(row -> !row.leave());
        assertThat(absences.count()).isEqualTo(1);
        attendance.approveLeave("P01", 14);
        records = concurrently(() -> attendance.recordPresenterAbsence("P01", 14), () -> attendance.recordPresenterAbsence("P01", 14));
        assertThat(records).allMatch(Absence::leave);
        assertThat(absences.count()).isEqualTo(1);
    }

    @Test
    void concurrentAttendancePassesSerializeCountsAndNeverDoubleCount() throws Exception {
        var passes = concurrently(() -> attendance.recordReviewerAttendance(14), () -> attendance.recordReviewerAttendance(14));
        assertThat(passes.stream().map(AttendancePass::reviewerAbsencesCreated).toList()).containsExactlyInAnyOrder(2, 0);
        assertThat(absences.count()).isEqualTo(2);
        for (var pass : passes) {
            assertThat(pass.reviewers()).allMatch(row -> row.reviewer().isQualified()
                    && row.reviewer().unexcusedAbsencesThroughWeek() == 1);
        }
    }

    @Test
    void concurrentLeaveAndAttendanceKeepLedgerAndQualificationConsistent() throws Exception {
        absence("R01", 13, false);
        absence("R01", 14, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        submit("R02", 14);
        concurrently(() -> { attendance.recordReviewerAttendance(14); return true; },
                () -> { attendance.approveLeave("R01", 14); return true; });
        assertThat(absences.count()).isEqualTo(2);
        assertThat(absences.findById(new StudentWeekId("R01", 14)).orElseThrow().getLeave()).isTrue();
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isTrue();
    }

    @Test
    void leaveApprovedAfterModeLookupIsFreshInAttendanceHandoff() throws Exception {
        absence("R01", 13, false);
        absence("R01", 14, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        submit("R02", 14);
        var modeRead = new CountDownLatch(1);
        var approvalDone = new CountDownLatch(1);
        doAnswer(invocation -> {
            var snapshot = invocation.callRealMethod();
            modeRead.countDown();
            if (!approvalDone.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Test approval timed out");
            return snapshot;
        }).when(participation).forWeek(14);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pass = executor.submit(() -> attendance.recordReviewerAttendance(14));
            try {
                assertThat(modeRead.await(20, TimeUnit.SECONDS)).isTrue();
                attendance.approveLeave("R01", 14);
            } finally {
                approvalDone.countDown();
            }
            var reviewer = result(pass.get(20, TimeUnit.SECONDS), "R01");
            assertThat(reviewer.reviewer().isQualified()).isTrue();
            assertThat(reviewer.reviewer().unexcusedAbsencesThroughWeek()).isEqualTo(1);
            assertThat(reviewer.absence().leave()).isTrue();
        }
    }

    @Test
    void qualificationFailureRollsBackWholeAttendancePass() {
        absence("R01", 13, false);
        absence("R02", 13, false);
        jdbc.execute("CREATE FUNCTION reject_t06_reviewer() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.reviewer_id='R02' AND NOT NEW.is_qualified THEN RAISE EXCEPTION 'synthetic T06 failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_t06 BEFORE UPDATE ON reviewer FOR EACH ROW EXECUTE FUNCTION reject_t06_reviewer()");
        try {
            assertThatThrownBy(() -> attendance.recordReviewerAttendance(14)).isInstanceOf(RuntimeException.class);
            assertThat(absences.count()).isEqualTo(2);
            assertThat(absences.existsById(new StudentWeekId("R01", 14))).isFalse();
            assertThat(absences.existsById(new StudentWeekId("R02", 14))).isFalse();
            assertThat(reviewers.findAll()).allMatch(row -> row.getIsQualified());
        } finally {
            jdbc.execute("DROP TRIGGER reject_t06 ON reviewer");
            jdbc.execute("DROP FUNCTION reject_t06_reviewer()");
        }
        noGrades();
    }

    @Test
    void failedQualificationRestoreRollsBackLeaveApproval() {
        absence("R01", 13, false);
        absence("R01", 14, false);
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        jdbc.execute("CREATE FUNCTION reject_t06_restore() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic T06 failure'; END $$");
        jdbc.execute("CREATE TRIGGER reject_t06_restore BEFORE UPDATE ON reviewer FOR EACH ROW EXECUTE FUNCTION reject_t06_restore()");
        try {
            assertThatThrownBy(() -> attendance.approveLeave("R01", 14)).isInstanceOf(RuntimeException.class);
            assertThat(absences.findById(new StudentWeekId("R01", 14)).orElseThrow().getLeave()).isFalse();
            assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isFalse();
        } finally {
            jdbc.execute("DROP TRIGGER reject_t06_restore ON reviewer");
            jdbc.execute("DROP FUNCTION reject_t06_restore()");
        }
    }

    @Test
    void attendanceJoinsCallerTransactionSoLaterGradingFailureCanRollItBack() {
        absence("R01", 13, false);
        var transaction = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            var pass = attendance.recordReviewerAttendance(14);
            assertThat(result(pass, "R01").reviewer().isQualified()).isFalse();
            throw new IllegalStateException("synthetic later phase failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(absences.count()).isEqualTo(1);
        assertThat(reviewers.findById("R01").orElseThrow().getIsQualified()).isTrue();
        noGrades();
    }

    @Test
    void oldAttendanceRoutesAreRemovedAndIncompleteConcludeLeaveApisAreNotPublished() throws Exception {
        for (String route : List.of("/api/form-processing/participant/14", "/api/presenter/participant/14")) {
            mvc.perform(get(route).header("Authorization", "Bearer " + admin))
                    .andExpect(response -> assertThat(response.getResponse().getStatus()).isIn(404, 405));
        }
        mvc.perform(post("/api/presenter/participants").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content("{}"))
                .andExpect(response -> assertThat(response.getResponse().getStatus()).isIn(404, 405));
        mvc.perform(post("/api/weeks/14/conclude").header("Authorization", "Bearer " + admin))
                .andExpect(response -> assertThat(response.getResponse().getStatus()).isIn(404, 405));
        mvc.perform(put("/api/weeks/14/absences/R01/leave").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content("{\"leave\":true}"))
                .andExpect(response -> assertThat(response.getResponse().getStatus()).isIn(404, 405));
        assertThat(absences.count()).isZero();
    }
}

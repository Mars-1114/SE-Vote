package com.isslab.se_form_backend.ballot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.isslab.se_form_backend.persistence.repository.FormSubmissionRepository;
import com.isslab.se_form_backend.security.JwtUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.*;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real security/HTTP/services/PostgreSQL with explicit disposable connection and synthetic credentials. */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/application-example.yaml",
        "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false", "spring.sql.init.mode=never",
        "admin.username=t05-admin", "admin.password=t05-admin-only",
        "jwt.secretKey=t05-integration-test-key-at-least-32-bytes",
        "spring.jpa.open-in-view=false"
})
@AutoConfigureMockMvc
@Import(WeeklyBallotApiIT.TestClockConfig.class)
class WeeklyBallotApiIT {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws Exception {
        String url = required("test.database.url");
        String user = required("test.database.username");
        String password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password);
             var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA t05_ballots");
            connection.setSchema("t05_ballots");
            statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
        }
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=t05_ballots");
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
    }

    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Supply isolated test property " + key);
        return value;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClockConfig {
        @Bean @Primary
        MutableClock ballotTestClock() { return new MutableClock(); }
    }

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>();
        void set(String instant) { now.set(Instant.parse(instant)); }
        @Override public ZoneId getZone() { return ZoneOffset.ofHours(-7); }
        @Override public Clock withZone(ZoneId zone) {
            return new Clock() {
                @Override public ZoneId getZone() { return zone; }
                @Override public Clock withZone(ZoneId next) { return MutableClock.this.withZone(next); }
                @Override public Instant instant() { return now.get(); }
            };
        }
        @Override public Instant instant() { return now.get(); }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtUtil jwt;
    @Autowired PasswordEncoder encoder;
    @Autowired FormSubmissionRepository submissions;
    @Autowired @Qualifier("ballotTestClock") MutableClock clock;
    String token;
    String otherToken;
    String admin;

    private String reviewerToken(String id) {
        var versions = jdbc.queryForList("select credential_version from reviewer where reviewer_id=?", java.util.UUID.class, id);
        return jwt.generateToken(id, versions.isEmpty() ? java.util.UUID.randomUUID() : versions.getFirst());
    }

    @BeforeEach
    void fixtures() {
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("t05_ballots");
        jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
        clock.set("2026-12-12T16:00:01.987Z");
        student("R01", true);
        student("R02", true);
        String hash = encoder.encode("000000");
        jdbc.update("insert into reviewer(reviewer_id,password_hashed,is_qualified,must_change_password) values (?, ?, true, false)", "R01", hash);
        jdbc.update("insert into reviewer(reviewer_id,password_hashed,is_qualified,must_change_password) values (?, ?, true, false)", "R02", hash);
        token = reviewerToken("R01");
        otherToken = reviewerToken("R02");
        admin = jwt.generateAdminToken("t05-admin");
    }

    void student(String id, boolean daytime) {
        jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,?,?)", id, "姓名 " + id, daytime, id + "@example.edu");
    }

    void presenter(String id, int week, int order) {
        if (jdbc.queryForObject("select count(*) from student where student_id=?", Integer.class, id) == 0) student(id, false);
        jdbc.update("insert into presenter(presenter_id,week,present_order) values (?,?,?)", id, week, order);
    }

    void schedule(int week, int count) {
        for (int i = 1; i <= count; i++) presenter("P0" + i, week, i);
    }

    void absence(String id, int week, boolean leave) {
        jdbc.update("insert into absence(student_id,week,leave) values (?,?,?)", id, week, leave);
    }

    ResultActions putBallot(String week, String bearer, String body) throws Exception {
        return mvc.perform(put("/api/weeks/" + week + "/submission").header("Authorization", "Bearer " + bearer)
                .contentType("application/json").content(body));
    }

    ResultActions context(int week, String bearer) throws Exception {
        return mvc.perform(get("/api/weeks/" + week + "/context").header("Authorization", "Bearer " + bearer));
    }

    String body(String best, String worst, String comment) throws Exception {
        return mapper.writeValueAsString(Map.of("bestPresenterId", best, "worstPresenterId", worst, "comment", comment));
    }

    JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    void noAttendanceOrGradesWritten() {
        assertThat(jdbc.queryForObject("select count(*) from reviewer_grade", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from presenter_grade", Integer.class)).isZero();
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 4})
    void votingForTwoThreeAndFourPresentersPersistsOnlyCompactChoices(int count) throws Exception {
        schedule(14, count);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.week").value(14))
                .andExpect(jsonPath("$.mode").value("VOTING")).andExpect(jsonPath("$.canSubmit").value(true))
                .andExpect(jsonPath("$.presenters.length()").value(count))
                .andExpect(jsonPath("$.reviewer.reviewerId").value("R01")).andExpect(jsonPath("$.submission").isEmpty());
        putBallot("14", token, body("P01", "P0" + count, "中文, \"回饋\"\n第二行"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewerId").value("R01"))
                .andExpect(jsonPath("$.week").value(14)).andExpect(jsonPath("$.bestPresenterId").value("P01"))
                .andExpect(jsonPath("$.worstPresenterId").value("P0" + count))
                .andExpect(jsonPath("$.comment").value("中文, \"回饋\"\n第二行"))
                .andExpect(jsonPath("$.submissionDateTime").value("2026-12-13T00:00:01+08:00"));
        assertThat(submissions.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isZero();
        noAttendanceOrGradesWritten();
    }

    @Test
    void contextUsesSameWeekAbsenceRegardlessOfLeaveAndStablePresentationOrder() throws Exception {
        presenter("P03", 14, 1);
        presenter("P01", 14, 1);
        presenter("P02", 14, 3);
        presenter("P04", 14, 4);
        presenter("P05", 13, 1);
        absence("P02", 14, true);
        absence("P04", 14, false);
        absence("P01", 13, false);
        absence("P03", 15, false);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("VOTING"))
                .andExpect(jsonPath("$.presenters.length()").value(2))
                .andExpect(jsonPath("$.presenters[0].presenterId").value("P01"))
                .andExpect(jsonPath("$.presenters[0].presenterName").value("姓名 P01"))
                .andExpect(jsonPath("$.presenters[1].presenterId").value("P03"));
        putBallot("14", token, body("P01", "P03", "")).andExpect(status().isOk());
        for (String id : java.util.List.of("P02", "P04", "P05", "unknown")) {
            putBallot("14", token, body("P01", id, "")).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("INVALID_BALLOT"));
        }
        assertThat(submissions.count()).isEqualTo(1);
        noAttendanceOrGradesWritten();
    }

    @Test
    void rejectsMissingNullAndSameChoicesInVotingWithoutCreatingRows() throws Exception {
        schedule(14, 2);
        for (String request : java.util.List.of("{}", "{\"bestPresenterId\":\"P01\"}",
                "{\"worstPresenterId\":\"P02\"}", "{\"bestPresenterId\":null,\"worstPresenterId\":null}",
                "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P01\"}")) {
            putBallot("14", token, request).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("INVALID_BALLOT"));
        }
        assertThat(submissions.count()).isZero();
    }

    @Test
    void rollCallRequiresExplicitNullChoicesAndPreservesComments() throws Exception {
        schedule(14, 2);
        absence("P02", 14, true);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ROLL_CALL"))
                .andExpect(jsonPath("$.canSubmit").value(true)).andExpect(jsonPath("$.presenters.length()").value(1));
        putBallot("14", token, "{\"bestPresenterId\":null,\"worstPresenterId\":null,\"comment\":\"  謝謝\n老師  \"}".replace("\n", "\\n"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bestPresenterId").isEmpty())
                .andExpect(jsonPath("$.worstPresenterId").isEmpty()).andExpect(jsonPath("$.comment").value("  謝謝\n老師  "));
        for (String request : java.util.List.of("{}", "{\"bestPresenterId\":null}", "{\"worstPresenterId\":null}",
                "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":null}", "{\"bestPresenterId\":null,\"worstPresenterId\":\"P01\"}")) {
            putBallot("14", token, request).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("INVALID_BALLOT"));
        }
        assertThat(submissions.count()).isEqualTo(1);
        noAttendanceOrGradesWritten();
    }

    @Test
    void noScheduleMeansNoClassAndNoMutation() throws Exception {
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("NO_CLASS"))
                .andExpect(jsonPath("$.presenters").isEmpty()).andExpect(jsonPath("$.canSubmit").value(false));
        putBallot("14", token, "{\"bestPresenterId\":null,\"worstPresenterId\":null}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NO_CLASS"));
        assertThat(submissions.count()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isZero();
        noAttendanceOrGradesWritten();
    }

    @Test
    void allPresentersAbsentAlsoMeansNoClassWithoutAssigningAnyGrades() throws Exception {
        schedule(14, 2);
        absence("P01", 14, true);
        absence("P02", 14, false);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("NO_CLASS"));
        putBallot("14", token, body("P01", "P02", "")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NO_CLASS"));
        assertThat(submissions.count()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isEqualTo(2);
        noAttendanceOrGradesWritten();
    }

    @ParameterizedTest @ValueSource(ints = {1, 2})
    void staleTokensCannotSubmitAfterDisqualificationButCanReadContext(int presenterCount) throws Exception {
        schedule(14, presenterCount);
        // Token was issued before the qualification changed.
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.reviewer.isQualified").value(false))
                .andExpect(jsonPath("$.canSubmit").value(false));
        String request = presenterCount == 1 ? "{\"bestPresenterId\":null,\"worstPresenterId\":null}" : body("P01", "P02", "");
        putBallot("14", token, request).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("REVIEWER_DISQUALIFIED"));
        assertThat(submissions.count()).isZero();
    }

    @Test
    void failedReplacementPreservesOriginalBallotAndTimestamp() throws Exception {
        schedule(14, 3);
        putBallot("14", token, body("P01", "P02", "original")).andExpect(status().isOk());
        clock.set("2026-12-13T10:45:22.333Z");
        putBallot("14", token, body("P01", "unknown", "invalid replacement")).andExpect(status().isUnprocessableEntity());
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.submission.comment").value("original"))
                .andExpect(jsonPath("$.submission.worstPresenterId").value("P02"))
                .andExpect(jsonPath("$.submission.submissionDateTime").value("2026-12-13T00:00:01+08:00"));
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='R01'");
        putBallot("14", token, body("P02", "P03", "blocked")).andExpect(status().isForbidden());
        assertThat(submissions.count()).isEqualTo(1);
    }

    @Test
    void replacementUpdatesExactlyOwnReviewerWeekAndServerTime() throws Exception {
        schedule(14, 3);
        schedule(15, 2);
        putBallot("14", token, body("P01", "P02", "first")).andExpect(status().isOk());
        putBallot("15", token, body("P02", "P01", "other week")).andExpect(status().isOk());
        putBallot("14", otherToken, body("P03", "P01", "other reviewer")).andExpect(status().isOk());
        clock.set("2026-12-13T16:59:59.999Z");
        putBallot("14", token, body("P03", "P02", "replacement")).andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionDateTime").value("2026-12-14T00:59:59+08:00"));
        assertThat(submissions.count()).isEqualTo(3);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.submission.comment").value("replacement"));
        context(15, token).andExpect(status().isOk()).andExpect(jsonPath("$.submission.comment").value("other week"));
        context(14, otherToken).andExpect(status().isOk()).andExpect(jsonPath("$.submission.comment").value("other reviewer"));
        noAttendanceOrGradesWritten();
    }

    @Test
    void modeChangeRevalidatesReplacementWithoutInventingSubmissionState() throws Exception {
        schedule(14, 2);
        putBallot("14", token, body("P01", "P02", "vote")).andExpect(status().isOk());
        absence("P02", 14, false);
        context(14, token).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ROLL_CALL"))
                .andExpect(jsonPath("$.submission.bestPresenterId").value("P01"));
        putBallot("14", token, body("P01", "P02", "stale vote")).andExpect(status().isUnprocessableEntity());
        putBallot("14", token, "{\"bestPresenterId\":null,\"worstPresenterId\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.comment").value("")).andExpect(jsonPath("$.bestPresenterId").isEmpty());
        assertThat(submissions.count()).isEqualTo(1);
    }

    @Test
    void commentsUseUtf16LimitAndOmittedNormalizesToEmpty() throws Exception {
        schedule(14, 2);
        for (String comment : java.util.List.of("中".repeat(200), "😀".repeat(100), "", " \n ")) {
            putBallot("14", token, body("P01", "P02", comment)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.comment").value(comment));
        }
        for (String comment : java.util.List.of("a".repeat(201), "😀".repeat(100) + "a")) {
            putBallot("14", token, body("P01", "P02", comment)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }
        putBallot("14", token, "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.comment").value(""));
    }

    @Test
    void rejectsInvalidJsonTypesAndAllClientControlledIdentityStateAndTime() throws Exception {
        schedule(14, 2);
        for (String request : java.util.List.of(
                "{\"bestPresenterId\":1,\"worstPresenterId\":\"P02\"}",
                "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":false}",
                "{\"bestPresenterId\":\" \",\"worstPresenterId\":\"P02\"}",
                "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\",\"comment\":null}",
                "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\",\"comment\":4}",
                "[]", "null", "{")) {
            putBallot("14", token, request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }
        for (String field : java.util.List.of("reviewerId", "submitterId", "week", "mode", "grade", "supportA",
                "supports", "submissionDateTime", "submitDateTime", "scores")) {
            var request = mapper.createObjectNode().put("bestPresenterId", "P01").put("worstPresenterId", "P02").put(field, "forged");
            putBallot("14", token, request.toString()).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.details[0].field").value(field));
        }
        assertThat(submissions.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "+1", "1.5", "1e2", "abc", "2147483648"})
    void rejectsNonPositiveNonDecimalOrOverflowPathWeeks(String week) throws Exception {
        for (String route : java.util.List.of("/context", "/submissions")) {
            mvc.perform(get("/api/weeks/" + week + route).header("Authorization", "Bearer " + (route.equals("/context") ? token : admin)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }
        putBallot(week, token, "{}").andExpect(status().isBadRequest());
        assertThat(submissions.count()).isZero();
    }

    @Test
    void requiresActualReviewerAndRejectsAdminEvenWithUserAuthority() throws Exception {
        schedule(14, 2);
        student("IN_SERVICE", false);
        context(14, admin).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        putBallot("14", admin, body("P01", "P02", "")).andExpect(status().isForbidden());
        for (String bearer : java.util.List.of(reviewerToken("missing"), reviewerToken("IN_SERVICE"))) {
            context(14, bearer).andExpect(status().isUnauthorized());
            putBallot("14", bearer, body("P01", "P02", "")).andExpect(status().isUnauthorized());
        }
        // Even a wrongly created Reviewer row must not turn an in-service student into a ballot identity.
        jdbc.update("insert into reviewer(reviewer_id,password_hashed,must_change_password) values ('IN_SERVICE','synthetic-test-hash',false)");
        context(14, reviewerToken("IN_SERVICE")).andExpect(status().isForbidden());
        putBallot("14", reviewerToken("IN_SERVICE"), body("P01", "P02", "")).andExpect(status().isForbidden());
        assertThat(submissions.count()).isZero();
    }

    @Test
    void unauthenticatedAndExpiredTokenRequestsReturn401() throws Exception {
        schedule(14, 2);
        mvc.perform(get("/api/weeks/14/context")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        mvc.perform(put("/api/weeks/14/submission").contentType("application/json").content(body("P01", "P02", "")))
                .andExpect(status().isUnauthorized());
        String expired = io.jsonwebtoken.Jwts.builder().setSubject("R01")
                .claim("roles", java.util.List.of("ROLE_USER")).setExpiration(new java.util.Date(0))
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor("t05-integration-test-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)),
                        io.jsonwebtoken.SignatureAlgorithm.HS256).compact();
        context(14, expired).andExpect(status().isUnauthorized());
        putBallot("14", expired, body("P01", "P02", "")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminListIsSortedAndReadOnlyAndReviewerCannotReadOthers() throws Exception {
        schedule(14, 2);
        context(14, token).andExpect(jsonPath("$.submission").isEmpty());
        putBallot("14", otherToken, body("P02", "P01", "second reviewer")).andExpect(status().isOk());
        putBallot("14", token, body("P01", "P02", "first reviewer")).andExpect(status().isOk());
        mvc.perform(get("/api/weeks/14/submissions").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.week").value(14))
                .andExpect(jsonPath("$.items[0].reviewerId").value("R01")).andExpect(jsonPath("$.items[1].reviewerId").value("R02"))
                .andExpect(jsonPath("$.items[0].comment").value("first reviewer"))
                .andExpect(jsonPath("$.items[0].submissionDateTime").value("2026-12-13T00:00:01+08:00"))
                .andExpect(jsonPath("$.items[0].passwordHashed").doesNotExist());
        mvc.perform(get("/api/weeks/15/submissions").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/weeks/14/submissions").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        assertThat(submissions.count()).isEqualTo(2);
        noAttendanceOrGradesWritten();
    }

    @Test
    void concurrentFirstSubmissionsSerializeAsReplacementsWithoutDuplicateRows() throws Exception {
        schedule(14, 2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            Callable<Integer> first = () -> {
                start.await();
                return putBallot("14", token, body("P01", "P02", "first")).andReturn().getResponse().getStatus();
            };
            Callable<Integer> second = () -> {
                start.await();
                return putBallot("14", token, body("P02", "P01", "second")).andReturn().getResponse().getStatus();
            };
            var a = executor.submit(first);
            var b = executor.submit(second);
            start.countDown();
            assertThat(a.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(b.get(20, TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(submissions.count()).isEqualTo(1);
        String comment = jdbc.queryForObject("select comment from form_submission", String.class);
        assertThat(comment).isIn("first", "second");
    }

    @Test
    void failedDatabaseReplacementRollsBackAndReturnsSanitizedError() throws Exception {
        schedule(14, 2);
        putBallot("14", token, body("P01", "P02", "original")).andExpect(status().isOk());
        jdbc.execute("CREATE FUNCTION reject_t05_submission() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic private failure detail'; END $$");
        jdbc.execute("CREATE TRIGGER reject_t05 BEFORE INSERT OR UPDATE ON form_submission FOR EACH ROW EXECUTE FUNCTION reject_t05_submission()");
        try {
            putBallot("14", token, body("P02", "P01", "must roll back")).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private failure"))));
            assertThat(jdbc.queryForObject("select comment from form_submission", String.class)).isEqualTo("original");
            assertThat(jdbc.queryForObject("select best_presenter_id from form_submission", String.class)).isEqualTo("P01");
            assertThat(submissions.count()).isEqualTo(1);
        } finally {
            jdbc.execute("DROP TRIGGER reject_t05 ON form_submission");
            jdbc.execute("DROP FUNCTION reject_t05_submission()");
        }
    }

    @Test
    void unexpectedPresenterOverflowFailsWithoutInventingModeOrWritingBallot() throws Exception {
        schedule(14, 5); // Bad fixture bypasses future registration API's four-presenter maximum.
        context(14, token).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        putBallot("14", token, body("P01", "P02", "")).andExpect(status().isInternalServerError());
        assertThat(submissions.count()).isZero();
    }

    @Test
    void oldReviewerRoutesAreRemovedWithoutCompatibilityWrites() throws Exception {
        schedule(14, 2);
        mvc.perform(post("/api/form-processing/").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{\"submitterId\":\"R02\",\"scores\":[]}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        mvc.perform(get("/api/presenter/").header("Authorization", "Bearer " + token))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        assertThat(submissions.count()).isZero();
        noAttendanceOrGradesWritten();
    }
}

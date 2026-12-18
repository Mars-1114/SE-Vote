package com.isslab.se_form_backend.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.isslab.se_form_backend.security.JwtUtil;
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
import org.springframework.test.web.servlet.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.location=classpath:/application-example.yaml", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false", "spring.sql.init.mode=never", "spring.jpa.open-in-view=false",
        "admin.username=t10-admin", "admin.password=t10-admin-only", "jwt.secretKey=t10-integration-test-key-at-least-32-bytes",
        "logging.file.path=target/t10-api-logs", "logging.config=classpath:logback-spring.xml"
})
@AutoConfigureMockMvc
class WeeklyAdminApiIT {
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) throws Exception {
        String url = required("test.database.url"), user = required("test.database.username"), password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA t10_api"); connection.setSchema("t10_api");
            statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
        }
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=t10_api");
        properties.add("spring.datasource.username", () -> user); properties.add("spring.datasource.password", () -> password);
    }
    private static String required(String key) {
        String value = System.getProperty(key); if (value == null || value.isBlank()) throw new IllegalStateException("Supply disposable database property " + key); return value;
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired JwtUtil jwt; @Autowired ObjectMapper mapper;
    @Autowired PasswordEncoder encoder;
    @Autowired org.springframework.core.env.ConfigurableEnvironment environment;
    String admin; String user;
    private String reviewerToken(String id) {
        var versions = jdbc.queryForList("select credential_version from reviewer where reviewer_id=?", java.util.UUID.class, id);
        return jwt.generateToken(id, versions.isEmpty() ? java.util.UUID.randomUUID() : versions.getFirst());
    }

    @BeforeEach void fixtures() {
        // Boot caches logging across test application contexts; apply this context's real configuration explicitly.
        assertThat(environment.getProperty("logging.file.path")).isEqualTo("target/t10-api-logs");
        var logging = org.springframework.boot.logging.LoggingSystem.get(getClass().getClassLoader());
        logging.cleanUp(); logging.beforeInitialize();
        logging.initialize(new org.springframework.boot.logging.LoggingInitializationContext(environment),
                "classpath:logback-spring.xml", org.springframework.boot.logging.LogFile.get(environment));
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("t10_api");
        jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
        String hash = encoder.encode("000000");
        for (int i = 0; i < 61; i++) {
            String id = "R%03d".formatted(i);
            jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,true,?)", id, "同學 " + id, id + "@example.edu");
            jdbc.update("insert into reviewer(reviewer_id,password_hashed,must_change_password) values (?,?,false)", id, hash);
        }
        for (int i = 1; i <= 6; i++) {
            String id = "P0" + i;
            jdbc.update("insert into student(student_id,name,class_type,email) values (?,?,false,?)", id, "報告者 " + id, id + "@example.edu");
        }
        admin = jwt.generateAdminToken("助教"); user = reviewerToken("R000");
    }
    ResultActions put(String route, String body, String token) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(route).header("Authorization", "Bearer " + token);
        if (body != null) request.contentType("application/json").content(body);
        return mvc.perform(request);
    }
    ResultActions post(String route, String body, String token) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).header("Authorization", "Bearer " + token);
        if (body != null) request.contentType("application/json").content(body);
        return mvc.perform(request);
    }
    ResultActions get(String route, String token) throws Exception { return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).header("Authorization", "Bearer " + token)); }
    void register(String id, int order) throws Exception { put("/api/weeks/14/presenters/" + id, "{\"presentOrder\":" + order + "}", admin).andExpect(status().isOk()); }
    void voting() throws Exception {
        for (int i = 1; i <= 3; i++) register("P0" + i, i);
        for (int i = 0; i < 61; i++) {
            jdbc.update("insert into form_submission(reviewer_id,week,best_presenter_id,worst_presenter_id,submission_date_time) values (?,14,?,?,'2026-12-14T10:00:00+08:00')",
                    "R%03d".formatted(i), i == 60 ? "P02" : "P01", i == 60 ? "P01" : "P02");
        }
    }

    @Test void registersReadsUpdatesAndRetainsAbsenceWithBooleanNullContract() throws Exception {
        register("P01", 2); register("P02", 1);
        put("/api/weeks/14/presenters/P02/absence", null, admin).andExpect(status().isOk());
        get("/api/weeks/14/presenters", admin).andExpect(status().isOk()).andExpect(jsonPath("$.week").value(14))
                .andExpect(jsonPath("$.items[0].presenterId").value("P02")).andExpect(jsonPath("$.items[0].participating").value(false))
                .andExpect(jsonPath("$.items[0].leave").value(false)).andExpect(jsonPath("$.items[1].leave").isEmpty());
        put("/api/weeks/14/absences/P02/leave", "{\"leave\":true}", admin).andExpect(status().isOk());
        put("/api/weeks/14/presenters/P02", "{\"presentOrder\":3}", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.leave").value(true)).andExpect(jsonPath("$.participating").value(false));
        assertThat(jdbc.queryForObject("select count(*) from presenter_grade", Integer.class)).isZero();
    }

    @Test void mixedBatchSingleUpdatesEnforceWholeWeekMaximumAndRollBackOrderChanges() throws Exception {
        for (int i = 1; i <= 3; i++) register("P0" + i, i);
        post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P01\",\"presentOrder\":9},{\"presenterId\":\"P04\",\"presentOrder\":4}]}", admin).andExpect(status().isOk());
        post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P01\",\"presentOrder\":99},{\"presenterId\":\"P05\",\"presentOrder\":5}]}", admin)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PRESENTER_LIMIT_EXCEEDED"));
        put("/api/weeks/14/presenters/P06", "{\"presentOrder\":6}", admin).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select count(*) from presenter where week=14", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select present_order from presenter where presenter_id='P01' and week=14", Integer.class)).isEqualTo(9);
        put("/api/weeks/15/presenters/P06", "{\"presentOrder\":1}", admin).andExpect(status().isOk());
    }

    @Test void concurrentRegistrationCannotExceedMaximumEvenForEmptyWeeks() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = pool.submit(() -> { start.await(); return post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P01\",\"presentOrder\":1},{\"presenterId\":\"P02\",\"presentOrder\":2},{\"presenterId\":\"P03\",\"presentOrder\":3}]}", admin).andReturn().getResponse().getStatus(); });
            var b = pool.submit(() -> { start.await(); return post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P04\",\"presentOrder\":1},{\"presenterId\":\"P05\",\"presentOrder\":2},{\"presenterId\":\"P06\",\"presentOrder\":3}]}", admin).andReturn().getResponse().getStatus(); });
            start.countDown(); assertThat(List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("select count(*) from presenter where week=14", Integer.class)).isEqualTo(3);
    }

    @Test void rejectsDuplicateInvalidAndNonPresenterRegistrationsAtomically() throws Exception {
        post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P01\",\"presentOrder\":1},{\"presenterId\":\"P01\",\"presentOrder\":2}]}", admin).andExpect(status().isBadRequest());
        post("/api/weeks/14/presenters/batch", "{\"presenters\":[{\"presenterId\":\"P01\",\"presentOrder\":1},{\"presenterId\":\"missing\",\"presentOrder\":2}]}", admin).andExpect(status().isNotFound());
        put("/api/weeks/14/presenters/R000", "{\"presentOrder\":1}", admin).andExpect(status().isBadRequest());
        for (String body : List.of("{\"presentOrder\":\"1\"}", "{\"presentOrder\":1.5}", "{\"presentOrder\":0}", "{\"presentOrder\":2147483648}", "{\"presentOrder\":true}", "{\"presentOrder\":1,\"week\":14}"))
            put("/api/weeks/14/presenters/P01", body, admin).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from presenter", Integer.class)).isZero();
    }

    @Test void adminConcludeGradeReadsOverrideRetryAndPresenterOnlyRecalculationMatchContract() throws Exception {
        voting();
        post("/api/weeks/14/conclude", null, admin).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("VOTING"))
                .andExpect(jsonPath("$.reviewerGradeRowsWritten").value(61)).andExpect(jsonPath("$.presenterGradeRowsWritten").value(3));
        post("/api/weeks/14/conclude", null, admin).andExpect(status().isOk()).andExpect(jsonPath("$.reviewerAbsencesCreated").value(0));
        get("/api/weeks/14/reviewer-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items[60].grade").value(60))
                .andExpect(jsonPath("$.items[60].gradeDisplay").value("60.0")).andExpect(jsonPath("$.items[60].supportA").isNumber());
        put("/api/weeks/14/reviewer-grades/R060/override", "{\"grade\":100}", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewerGrade.gradeDisplay").value("100.0")).andExpect(jsonPath("$.presenterGradesRecalculated").value(3));
        put("/api/weeks/14/reviewer-grades/R060/override", "{\"grade\":100}", admin).andExpect(status().isOk()).andExpect(jsonPath("$.presenterGradesRecalculated").value(0));
        var before = jdbc.queryForList("select * from reviewer_grade where week=14 order by reviewer_id");
        post("/api/weeks/14/presenter-grades/recalculate", null, admin).andExpect(status().isOk()).andExpect(jsonPath("$.presenterGradeRowsWritten").value(3));
        assertThat(jdbc.queryForList("select * from reviewer_grade where week=14 order by reviewer_id")).isEqualTo(before);
        get("/api/weeks/14/presenter-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].grade").value(6070.0 / 61))
                .andExpect(jsonPath("$.items[0].gradeDisplay").value("99.5"));
    }

    @Test void gradeReadsAreSideEffectFreeKeepNullZeroDistinctAndRoundHalfUpOnce() throws Exception {
        register("P01", 2); register("P02", 1);
        get("/api/weeks/14/reviewer-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        get("/api/weeks/14/presenter-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        jdbc.update("insert into reviewer_grade(reviewer_id,week,grade) values ('R000',14,null),('R001',14,0)");
        jdbc.update("insert into presenter_grade(presenter_id,week,grade) values ('P01',14,88.25),('P02',14,88.249)");
        get("/api/weeks/14/reviewer-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].grade").isEmpty())
                .andExpect(jsonPath("$.items[0].gradeDisplay").isEmpty()).andExpect(jsonPath("$.items[1].gradeDisplay").value("0.0"));
        get("/api/weeks/14/presenter-grades", admin).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].presenterId").value("P02"))
                .andExpect(jsonPath("$.items[0].grade").value(88.249)).andExpect(jsonPath("$.items[0].gradeDisplay").value("88.2"))
                .andExpect(jsonPath("$.items[1].gradeDisplay").value("88.3"));
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select grade from presenter_grade where presenter_id='P01'", Double.class)).isEqualTo(88.25);
    }

    @Test void leaveEndpointRestoresNullGradePreservesQualificationPrecedenceAndDoesNotRevoke() throws Exception {
        voting();
        jdbc.update("delete from form_submission where reviewer_id='R060'");
        jdbc.update("insert into absence(student_id,week,leave) values ('R060',13,false)");
        post("/api/weeks/14/conclude", null, admin).andExpect(status().isOk());
        put("/api/weeks/14/absences/R060/leave", "{\"leave\":true}", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewer.isQualified").value(true)).andExpect(jsonPath("$.reviewerGrade.grade").isEmpty())
                .andExpect(jsonPath("$.reviewerGrade.gradeDisplay").isEmpty()).andExpect(jsonPath("$.presenterGrade").isEmpty());
        put("/api/weeks/14/absences/R060/leave", "{\"leave\":true}", admin).andExpect(status().isOk());
        for (String body : List.of("{\"leave\":false}", "{\"leave\":\"true\"}", "{\"leave\":true,\"grade\":100}"))
            put("/api/weeks/14/absences/R060/leave", body, admin).andExpect(status().isBadRequest());
        put("/api/weeks/14/absences/missing/leave", "{\"leave\":true}", admin).andExpect(status().isNotFound());
    }

    @Test void allAdministrativeRoutesRequireAdminAndNoBodyOperationsRejectPayloads() throws Exception {
        String[] gets = {"presenters", "reviewer-grades", "presenter-grades", "submissions", "absences"};
        for (String suffix : gets) {
            get("/api/weeks/14/" + suffix, user).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/weeks/14/" + suffix)).andExpect(status().isUnauthorized());
        }
        post("/api/weeks/14/conclude", null, user).andExpect(status().isForbidden());
        post("/api/weeks/14/presenter-grades/recalculate", null, user).andExpect(status().isForbidden());
        put("/api/weeks/14/absences/R000/leave", "{\"leave\":true}", user).andExpect(status().isForbidden());
        put("/api/weeks/14/reviewer-grades/R000/override", "{\"grade\":100}", user).andExpect(status().isForbidden());
        put("/api/weeks/14/presenters/P01", "{\"presentOrder\":1}", user).andExpect(status().isForbidden());
        post("/api/weeks/14/presenters/batch", "{\"presenters\":[]}", user).andExpect(status().isForbidden());
        post("/api/weeks/14/conclude", "{}", admin).andExpect(status().isBadRequest());
        post("/api/weeks/14/presenter-grades/recalculate", "{}", admin).andExpect(status().isBadRequest());
        put("/api/weeks/14/reviewer-grades/R000/override", "{\"grade\":60}", admin).andExpect(status().isBadRequest());
        put("/api/weeks/14/reviewer-grades/R000/override", "{\"grade\":\"100\"}", admin).andExpect(status().isBadRequest());
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "1.5", "abc", "2147483648"})
    void newRoutesRejectInvalidPathWeeks(String week) throws Exception {
        get("/api/weeks/" + week + "/presenters", admin).andExpect(status().isBadRequest());
        get("/api/weeks/" + week + "/reviewer-grades", admin).andExpect(status().isBadRequest());
        post("/api/weeks/" + week + "/conclude", null, admin).andExpect(status().isBadRequest());
    }

    @Test void removedAdministrativeAndExportRoutesHaveNoHandlersOrCompatibilityAliases() throws Exception {
        for (String route : List.of("/api/grade/save", "/api/grade/save/batch/14", "/api/presenter/batch", "/api/form-score/", "/api/export/reviewer/14")) {
            post(route, "{}", admin).andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404,405));
        }
        for (String route : List.of("/api/presenter/14", "/api/form-score/14", "/api/export/score-records/14"))
            get(route, admin).andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404,405));
        assertThat(jdbc.queryForObject("select count(*) from presenter", Integer.class)).isZero();
    }

    @Test void readinessAndOverrideFailuresReturnLocalizedSanitizedCodes() throws Exception {
        register("P01",1); register("P02",2);
        post("/api/weeks/14/presenter-grades/recalculate", null, admin).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GRADING_NOT_READY")).andExpect(jsonPath("$.error.message").value("尚未完成本週評分者成績計算。"));
        put("/api/weeks/14/reviewer-grades/R000/override", "{\"grade\":100}", admin).andExpect(status().isNotFound());
        post("/api/weeks/15/conclude", null, admin).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("NO_CLASS"));
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isZero();
    }

    @Test void corsRejectionIsLocalizedJsonAndApprovedPreflightSupportsPatch() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/students/P01")
                .header("Origin", "https://unapproved.example").header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/students/P01")
                .header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test void configuredUtf8FileLogsRejectionsAndRolledBackFailuresOnceWithoutSecretsOrPayloads() throws Exception {
        voting();
        Path path = Path.of("target/t10-api-logs/se-vote.log");
        assertThat(path).exists();
        int before = Files.readString(path, StandardCharsets.UTF_8).length();
        String secret = "T10_PASSWORD_TOKEN_HASH_COMMENT_SECRET";
        String fakeHash = encoder.encode(secret);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType("application/json").content(mapper.writeValueAsString(Map.of("username","R000","password",secret))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        put("/api/weeks/14/presenters/P01", "{\"presentOrder\":\"1\"}", admin).andExpect(status().isBadRequest());
        get("/api/students/missing?token=" + secret, admin).andExpect(status().isNotFound());
        get("/api/students/" + user + "?access_token=" + secret, admin).andExpect(status().isNotFound());

        jdbc.execute("CREATE FUNCTION reject_t10_account() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.reviewer_id='LOGFAIL' THEN RAISE EXCEPTION '" + secret + " " + fakeHash + "'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_t10_account BEFORE INSERT ON reviewer FOR EACH ROW EXECUTE FUNCTION reject_t10_account()");
        try {
            post("/api/students", "{\"studentId\":\"LOGFAIL\",\"name\":\"" + secret + "\",\"classType\":true,\"email\":\"a@example.edu\"}", admin)
                    .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.error.message").value("系統處理失敗，請洽助教。"));
            assertThat(jdbc.queryForObject("select count(*) from student where student_id='LOGFAIL'", Integer.class)).isZero();
        } finally { jdbc.execute("DROP TRIGGER reject_t10_account ON reviewer"); jdbc.execute("DROP FUNCTION reject_t10_account()"); }

        jdbc.execute("CREATE FUNCTION reject_t10_ballot() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION '" + secret + "'; END $$");
        jdbc.execute("CREATE TRIGGER reject_t10_ballot BEFORE UPDATE ON form_submission FOR EACH ROW EXECUTE FUNCTION reject_t10_ballot()");
        try {
            put("/api/weeks/14/submission", "{\"bestPresenterId\":\"P01\",\"worstPresenterId\":\"P02\",\"comment\":\"" + secret + "\"}", user)
                    .andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("select comment from form_submission where reviewer_id='R000' and week=14", String.class)).isEmpty();
        } finally { jdbc.execute("DROP TRIGGER reject_t10_ballot ON form_submission"); jdbc.execute("DROP FUNCTION reject_t10_ballot()"); }

        jdbc.execute("CREATE FUNCTION reject_t10_grades() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.presenter_id='P03' THEN RAISE EXCEPTION '" + secret + "'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_t10_grades BEFORE INSERT ON presenter_grade FOR EACH ROW EXECUTE FUNCTION reject_t10_grades()");
        try {
            post("/api/weeks/14/conclude", null, admin).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("select count(*) from reviewer_grade", Integer.class)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from presenter_grade", Integer.class)).isZero();
        } finally { jdbc.execute("DROP TRIGGER reject_t10_grades ON presenter_grade"); jdbc.execute("DROP FUNCTION reject_t10_grades()"); }
        String logged = Files.readString(path, StandardCharsets.UTF_8).substring(before);
        assertThat(logged).contains("+08:00", "WARN", "ERROR", "actor=助教", "route=/api/auth/login", "UNAUTHENTICATED",
                "INVALID_REQUEST", "operation=conclude", "week=14", "sqlState=P0001", "WeeklyGradingTransactions");
        assertThat(logged).doesNotContain(secret, fakeHash, user, admin, "t10-integration-test-key-at-least-32-bytes", "access_token=", "?token=");
        assertThat(logged.lines().filter(line -> line.contains("code=INTERNAL_ERROR")).count()).isEqualTo(3);
        assertThat(logged.lines().filter(line -> line.contains("operation=conclude") && line.contains("code=INTERNAL_ERROR")).count()).isEqualTo(1);
    }
}

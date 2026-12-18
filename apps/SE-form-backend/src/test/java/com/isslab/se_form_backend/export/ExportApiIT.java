package com.isslab.se_form_backend.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.isslab.se_form_backend.security.JwtUtil;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.DriverManager;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.location=classpath:/application-example.yaml", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false", "spring.sql.init.mode=never", "spring.jpa.open-in-view=false",
        "admin.username=t12-admin", "admin.password=t12-admin-only",
        "jwt.secretKey=t12-integration-test-key-at-least-32-bytes",
        "logging.file.path=target/t12-export-logs", "logging.config=classpath:logback-spring.xml"
})
@AutoConfigureMockMvc
@Import(ExportApiIT.FixedTime.class)
class ExportApiIT {
    private static final Path OUTPUT = Path.of("target", "t12-exports-" + UUID.randomUUID()).toAbsolutePath();
    @TestConfiguration static class FixedTime {
        @Bean @Primary Clock testClock() { return Clock.fixed(Instant.parse("2026-12-10T07:00:00Z"), ZoneOffset.ofHours(-7)); }
    }
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) throws Exception {
        String url = required("test.database.url"), user = required("test.database.username"), password = required("test.database.password");
        try (var connection = DriverManager.getConnection(url, user, password); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA t12_exports"); connection.setSchema("t12_exports");
            statement.execute(new ClassPathResource("db/schema-v1.sql").getContentAsString(StandardCharsets.UTF_8));
        }
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=t12_exports");
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
        properties.add("csv.output-path.grades", () -> OUTPUT.resolve("grades").toString());
        properties.add("csv.output-path.forms", () -> OUTPUT.resolve("forms").toString());
        properties.add("csv.output-path.records", () -> OUTPUT.resolve("records").toString());
    }
    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Supply disposable database property " + key);
        return value;
    }

    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired JwtUtil jwt; @Autowired ObjectMapper mapper;
    @Autowired org.springframework.core.env.ConfigurableEnvironment environment;
    String admin; String reviewer;
    private String reviewerToken(String id) {
        var versions = jdbc.queryForList("select credential_version from reviewer where reviewer_id=?", java.util.UUID.class, id);
        return jwt.generateToken(id, versions.isEmpty() ? java.util.UUID.randomUUID() : versions.getFirst());
    }

    @BeforeEach void fixtures() throws Exception {
        var logging = org.springframework.boot.logging.LoggingSystem.get(getClass().getClassLoader());
        logging.cleanUp(); logging.beforeInitialize();
        logging.initialize(new org.springframework.boot.logging.LoggingInitializationContext(environment),
                "classpath:logback-spring.xml", org.springframework.boot.logging.LogFile.get(environment));
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("t12_exports");
        jdbc.execute("TRUNCATE form_submission,reviewer_grade,presenter_grade,absence,presenter,reviewer,student");
        if (Files.exists(OUTPUT)) {
            try (var paths = Files.walk(OUTPUT)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        for (int i = 0; i < 6; i++) addReviewer(i);
        for (int i = 1; i <= 4; i++) {
            String id = "P0" + i;
            jdbc.update("insert into student values (?, ?,false,?)", id, "報告者 " + id, id + "@example.invalid");
        }
        admin = jwt.generateAdminToken("助教"); reviewer = reviewerToken("000");
    }
    void addReviewer(int i) {
        String id = "%03d".formatted(i);
        jdbc.update("insert into student values (?,?,true,?)", id, "同學 " + id, id + "@example.invalid");
        jdbc.update("insert into reviewer(reviewer_id,password_hashed,must_change_password) values (?,'SECRET-hash-never-export',false)", id);
    }
    void schedule(int week, int count) {
        for (int i = 1; i <= count; i++) jdbc.update("insert into presenter values (?,?,?)", "P0" + i, week, i);
    }
    void ballot(String id, int week, String best, String worst, String comment) {
        jdbc.update("insert into form_submission values (?,?,?,?,?,?::timestamptz)", id, week, best, worst, comment, "2026-12-10T07:05:09Z");
    }
    ResultActions request(String week, String kind, String body, String token) throws Exception {
        var request = post("/api/weeks/" + week + "/exports/" + kind);
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType("application/json").content(body);
        return mvc.perform(request);
    }
    ExportResult export(int week, ExportKind kind) throws Exception {
        String json = request(Integer.toString(week), kind.value(), null, admin).andExpect(status().isCreated())
                .andExpect(jsonPath("$.encoding").value("UTF-8"))
                .andExpect(jsonPath("$.generatedAt").value("2026-12-10T15:00:00+08:00"))
                .andReturn().getResponse().getContentAsString();
        var result = mapper.readValue(json, ExportResult.class);
        assertThat(result.week()).isEqualTo(week);
        assertThat(result.kind()).isEqualTo(kind.value());
        assertThat(result.fileName()).startsWith(kind.value() + "_20261210T150000+0800_").endsWith(".csv");
        assertThat(result.relativePath()).isEqualTo(week + "/" + result.fileName());
        assertThat(Path.of(result.relativePath()).isAbsolute()).isFalse();
        assertThat(json).doesNotContain(OUTPUT.toString(), "SECRET", "password", "Hashed");
        return result;
    }
    Path file(ExportResult result) {
        String category = switch (ExportKind.parse(result.kind())) {
            case REVIEWER_GRADES, PRESENTER_GRADES -> "grades";
            case SUBMISSIONS, ABSENCES -> "forms";
            case VOTES -> "records";
        };
        return OUTPUT.resolve(category).resolve(result.relativePath());
    }
    List<CSVRecord> records(ExportResult result) throws Exception {
        try (var parser = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).build()
                .parse(Files.newBufferedReader(file(result), StandardCharsets.UTF_8))) {
            assertThat(parser.getHeaderNames()).containsExactly(ExportKind.parse(result.kind()).header());
            var rows = parser.getRecords();
            assertThat(rows).hasSize(result.rowCount());
            return rows;
        }
    }

    @ParameterizedTest @ValueSource(strings = {"reviewer-grades", "presenter-grades", "submissions", "votes", "absences"})
    void emptyWeekWritesOnlyExactHeaderWithoutCalculatingAnything(String kind) throws Exception {
        var result = export(99, ExportKind.parse(kind));
        assertThat(result.rowCount()).isZero();
        assertThat(Files.readString(file(result))).isEqualTo(String.join(",", ExportKind.parse(kind).header()) + "\r\n");
        assertThat(jdbc.queryForObject("select count(*) from reviewer_grade", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from absence", Integer.class)).isZero();
    }

    @Test void reviewerGradesIncludeAllOutcomesPreserveNullAndFullSupportPrecision() throws Exception {
        var outcomes = Arrays.asList(100.0, 60.0, null, 0.0, 75.0, 88.249);
        double support = Math.nextUp(0.3815);
        for (int i = 0; i < outcomes.size(); i++) jdbc.update("insert into reviewer_grade values (?,?,?,?,?)",
                "%03d".formatted(i), 14, i < 2 ? support : null, i < 2 ? 0.12345678901234567 : null, outcomes.get(i));
        var before = jdbc.queryForList("select * from reviewer_grade order by reviewer_id");
        var result = export(14, ExportKind.REVIEWER_GRADES);
        var rows = records(result);
        assertThat(rows.stream().map(row -> row.get("reviewerId"))).containsExactly("000", "001", "002", "003", "004", "005");
        assertThat(rows.stream().map(row -> row.get("grade"))).containsExactly("100.0", "60.0", "", "0.0", "75.0", "88.2");
        assertThat(Double.parseDouble(rows.getFirst().get("supportA"))).isEqualTo(support);
        assertThat(Double.parseDouble(rows.getFirst().get("supportC"))).isEqualTo(0.12345678901234567);
        assertThat(Files.readString(file(result))).contains("14,002,,,\r\n", "14,003,,,0.0\r\n");
        assertThat(jdbc.queryForList("select * from reviewer_grade order by reviewer_id")).isEqualTo(before);
    }

    @Test void presenterGradesUseScheduleOrderThenIdAndOneHalfUpStepWithoutChangingStorage() throws Exception {
        schedule(14, 4);
        jdbc.update("update presenter set present_order=1 where presenter_id in ('P02','P03') and week=14");
        jdbc.update("update presenter set present_order=2 where presenter_id='P01' and week=14");
        jdbc.update("insert into presenter_grade values ('P01',14,88.25),('P02',14,88.24),('P03',14,88.249),('P04',14,null)");
        var before = jdbc.queryForList("select * from presenter_grade order by presenter_id");
        var result = export(14, ExportKind.PRESENTER_GRADES); var rows = records(result);
        assertThat(rows.stream().map(row -> row.get("presenterId"))).containsExactly("P02", "P03", "P01", "P04");
        assertThat(rows.stream().map(row -> row.get("grade"))).containsExactly("88.2", "88.2", "88.3", "");
        assertThat(jdbc.queryForList("select * from presenter_grade order by presenter_id")).isEqualTo(before);
        jdbc.update("update presenter_grade set grade=0 where presenter_id='P04'");
        assertThat(records(export(14, ExportKind.PRESENTER_GRADES)).getLast().get("grade")).isEqualTo("0.0");
    }

    @Test void submissionsRoundTripChineseQuotesAndLineBreaksAndNormalizeTimestampsToUtc8() throws Exception {
        schedule(14, 2);
        String comment = "中文,含\"引號\"\r\n第二行\n第三行";
        ballot("001", 14, "P02", "P01", "");
        ballot("000", 14, "P01", "P02", comment);
        var result = export(14, ExportKind.SUBMISSIONS); var rows = records(result);
        assertThat(rows.getFirst().get("reviewerId")).isEqualTo("000");
        assertThat(rows.getFirst().get("comment")).isEqualTo(comment);
        assertThat(rows.getFirst().get("submissionDateTime")).isEqualTo("2026-12-10T15:05:09+08:00");
        assertThat(rows.getLast().get("comment")).isEmpty();
        String raw = Files.readString(file(result));
        assertThat(raw).startsWith("week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime\r\n");
        assertThat(raw).contains("\"中文,含\"\"引號\"\"\r\n第二行\n第三行\"");
        assertThat(raw).doesNotStartWith("\uFEFF");
        assertThat(raw).endsWith("\r\n");
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 4})
    void rawVotesExpandEveryValidBallotIncludingFlaggedAndDisqualifiedReviewers(int count) throws Exception {
        schedule(14, count);
        ballot("001", 14, "P02", "P01", "");
        ballot("000", 14, "P01", "P02", "");
        jdbc.update("insert into reviewer_grade values ('000',14,0.4,0.5,100),('001',14,0.1,0.1,60)");
        jdbc.update("update reviewer set is_qualified=false where reviewer_id='001'");
        ballot("002", 14, null, null, "old roll-call row is not a voting ballot");
        var result = export(14, ExportKind.VOTES); var rows = records(result);
        assertThat(rows).hasSize(count * 2);
        assertThat(rows.subList(0, count).stream().map(row -> row.get("reviewerId"))).containsOnly("000");
        assertThat(rows.subList(count, count * 2).stream().map(row -> row.get("reviewerId"))).containsOnly("001");
        assertThat(rows.get(0).get("score")).isEqualTo("A");
        assertThat(rows.get(1).get("score")).isEqualTo("C");
        assertThat(rows.get(count).get("score")).isEqualTo("C");
        assertThat(rows.get(count + 1).get("score")).isEqualTo("A");
        for (int i = 2; i < count; i++) assertThat(rows.get(i).get("score")).isEqualTo("B");
        assertThat(rows.subList(0, count).stream().map(row -> row.get("presenterId")))
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, count).mapToObj(i -> "P0" + i).toList());
    }

    @Test void absentPresentersAndInvalidStoredChoicesDoNotProduceFabricatedVotes() throws Exception {
        schedule(14, 4);
        ballot("000", 14, "P01", "P02", "");
        ballot("001", 14, "P04", "P01", "");
        jdbc.update("insert into absence values ('P04',14,true)");
        var rows = records(export(14, ExportKind.VOTES));
        assertThat(rows).hasSize(3);
        assertThat(rows.stream().map(row -> row.get("reviewerId"))).containsOnly("000");
        assertThat(rows.stream().map(row -> row.get("presenterId"))).containsExactly("P01", "P02", "P03");
    }

    @Test void rollCallPreservesNullSubmissionsButRollCallAndNoClassHaveNoVotes() throws Exception {
        schedule(15, 1);
        ballot("000", 15, null, null, "");
        var result = export(15, ExportKind.SUBMISSIONS); var rows = records(result);
        assertThat(rows.getFirst().get("bestPresenterId")).isEmpty();
        assertThat(rows.getFirst().get("worstPresenterId")).isEmpty();
        assertThat(Files.readString(file(result))).contains("15,000,,,");
        assertThat(records(export(15, ExportKind.VOTES))).isEmpty();
        jdbc.update("insert into absence values ('P01',15,false)");
        assertThat(records(export(15, ExportKind.VOTES))).isEmpty();
    }

    @Test void absencesIncludeBothRolesAndBothLeaveFlagsSortedByTextualId() throws Exception {
        jdbc.update("insert into absence values ('P01',14,false),('001',14,true),('000',14,false),('002',15,true)");
        var rows = records(export(14, ExportKind.ABSENCES));
        assertThat(rows.stream().map(row -> row.get("studentId"))).containsExactly("000", "001", "P01");
        assertThat(rows.stream().map(row -> row.get("leave"))).containsExactly("false", "true", "false");
        assertThat(rows.stream().map(row -> row.get("week"))).containsOnly("14");
    }

    @Test void adminOnlyStrictRouteAndBodyValidationNeverCreateFiles() throws Exception {
        request("14", "votes", null, null).andExpect(status().isUnauthorized());
        request("14", "votes", null, reviewer).andExpect(status().isForbidden());
        request("14", "score-records", null, admin).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        for (String week : List.of("0", "-1", "1.5", "2147483648", "abc"))
            request(week, "votes", null, admin).andExpect(status().isBadRequest());
        for (String body : List.of("{}", "null", "{\"path\":\"elsewhere\"}", " "))
            request("14", "votes", body, admin).andExpect(status().isBadRequest());
        mvc.perform(get("/api/weeks/14/exports/votes").header("Authorization", "Bearer " + admin))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/api/export/score-records/14").header("Authorization", "Bearer " + admin)).andExpect(status().isNotFound());
        mvc.perform(post("/api/weeks/14/score-records").header("Authorization", "Bearer " + admin)).andExpect(status().isNotFound());
        assertThat(Files.exists(OUTPUT)).isFalse();
    }

    @Test void sameSecondExportsHaveUniqueFilesAndNoAppendedDuplicateHeader() throws Exception {
        var first = export(14, ExportKind.REVIEWER_GRADES);
        var second = export(14, ExportKind.REVIEWER_GRADES);
        assertThat(first.fileName()).isNotEqualTo(second.fileName());
        assertThat(Files.readString(file(first))).isEqualTo(Files.readString(file(second)));
        try (var paths = Files.list(file(first).getParent())) { assertThat(paths.toList()).hasSize(2); }
    }

    @Test void realIoFailureReturnsOnlyExportFailedAndLogsOneSanitizedKindWeekCause() throws Exception {
        Path log = Path.of("target/t12-export-logs/se-vote.log");
        int before = Files.readString(log).length();
        Files.createDirectories(OUTPUT.resolve("forms"));
        Files.writeString(OUTPUT.resolve("forms/15"), "SECRET-output-path-marker");
        request("15", "submissions", null, admin).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("EXPORT_FAILED"))
                .andExpect(jsonPath("$.fileName").doesNotExist()).andExpect(jsonPath("$.relativePath").doesNotExist());
        assertThat(Files.readString(OUTPUT.resolve("forms/15"))).isEqualTo("SECRET-output-path-marker");
        String logged = Files.readString(log).substring(before);
        var matching = logged.lines().filter(line -> line.contains("operation=export") && line.contains("kind=submissions") && line.contains("week=15")).toList();
        assertThat(matching).hasSize(1);
        assertThat(matching.getFirst()).contains("code=EXPORT_FAILED", "java.nio.file.FileAlreadyExistsException");
        assertThat(logged).doesNotContain("SECRET-output-path-marker", "SECRET-hash-never-export", "t12-admin-only", "t12-integration-test-key");
        try (var paths = Files.walk(OUTPUT)) { assertThat(paths.toList()).noneMatch(path -> path.toString().endsWith(".csv") || path.toString().endsWith(".tmp")); }
    }

    @Test void realPersistenceFailureHasNoFileAndExportFailedWithSafeSqlDiagnostics() throws Exception {
        jdbc.execute("ALTER TABLE reviewer_grade RENAME TO reviewer_grade_unavailable");
        try {
            request("14", "reviewer-grades", null, admin).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error.code").value("EXPORT_FAILED"))
                    .andExpect(jsonPath("$.fileName").doesNotExist());
        } finally { jdbc.execute("ALTER TABLE reviewer_grade_unavailable RENAME TO reviewer_grade"); }
        assertThat(Files.exists(OUTPUT)).isFalse();
        String logged = Files.readString(Path.of("target/t12-export-logs/se-vote.log"));
        assertThat(logged).contains("operation=export", "kind=reviewer-grades", "week=14", "code=EXPORT_FAILED", "sqlState=42P01");
        assertThat(logged).doesNotContain("SECRET-hash-never-export");
    }

    @Test void exportsReflectPersistedConcludeAndOverrideWithoutChangingRawBallotsOrSupports() throws Exception {
        schedule(14, 3);
        for (int i = 6; i < 61; i++) addReviewer(i);
        for (int i = 0; i < 60; i++) ballot("%03d".formatted(i), 14, "P01", "P02", "");
        ballot("060", 14, "P02", "P01", "");
        mvc.perform(post("/api/weeks/14/conclude").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        var gradesBefore = records(export(14, ExportKind.PRESENTER_GRADES));
        var reviewerBefore = records(export(14, ExportKind.REVIEWER_GRADES));
        assertThat(reviewerBefore.getLast().get("grade")).isEqualTo("60.0");
        String votesBefore = Files.readString(file(export(14, ExportKind.VOTES)));
        assertThat(votesBefore.lines().count()).isEqualTo(184);
        var supports = jdbc.queryForList("select reviewer_id,support_a,support_c from reviewer_grade order by reviewer_id");
        mvc.perform(put("/api/weeks/14/reviewer-grades/060/override").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content("{\"grade\":100}")).andExpect(status().isOk());
        var presenterSnapshot = jdbc.queryForList("select * from presenter_grade order by presenter_id");
        var gradesAfter = records(export(14, ExportKind.PRESENTER_GRADES));
        var reviewersAfter = records(export(14, ExportKind.REVIEWER_GRADES));
        assertThat(reviewersAfter.getLast().get("grade")).isEqualTo("100.0");
        assertThat(gradesBefore.getFirst().get("grade")).isEqualTo("100.0");
        assertThat(gradesAfter.getFirst().get("grade")).isEqualTo("99.5");
        assertThat(gradesAfter.get(1).get("grade")).isEqualTo("70.5");
        assertThat(gradesAfter.get(2).get("grade")).isEqualTo("85.0");
        assertThat(Files.readString(file(export(14, ExportKind.VOTES)))).isEqualTo(votesBefore);
        assertThat(jdbc.queryForList("select reviewer_id,support_a,support_c from reviewer_grade order by reviewer_id")).isEqualTo(supports);
        assertThat(jdbc.queryForList("select * from presenter_grade order by presenter_id")).isEqualTo(presenterSnapshot);
    }

    @Test void concludedRollCallAndNoClassExportDirectGradesWithoutInventingSupportsOrReviewerRows() throws Exception {
        schedule(15, 2);
        ballot("000", 15, null, null, "點名");
        jdbc.update("insert into absence values ('P02',15,true),('001',15,true),('005',13,false),('005',14,false)");
        mvc.perform(post("/api/weeks/15/conclude").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ROLL_CALL"));
        var reviewers = records(export(15, ExportKind.REVIEWER_GRADES));
        assertThat(reviewers.stream().map(row -> row.get("grade"))).containsExactly("100.0", "", "75.0", "75.0", "75.0", "0.0");
        assertThat(reviewers.stream().map(row -> row.get("supportA"))).containsOnly("");
        assertThat(reviewers.stream().map(row -> row.get("supportC"))).containsOnly("");
        assertThat(records(export(15, ExportKind.PRESENTER_GRADES)).stream().map(row -> row.get("grade")))
                .containsExactly("100.0", "");
        assertThat(records(export(15, ExportKind.VOTES))).isEmpty();
        schedule(16, 2);
        jdbc.update("insert into absence values ('P01',16,false),('P02',16,true)");
        mvc.perform(post("/api/weeks/16/conclude").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("NO_CLASS"));
        assertThat(records(export(16, ExportKind.PRESENTER_GRADES)).stream().map(row -> row.get("grade")))
                .containsExactly("0.0", "");
        assertThat(records(export(16, ExportKind.REVIEWER_GRADES))).isEmpty();
        assertThat(records(export(16, ExportKind.ABSENCES))).hasSize(2);
        assertThat(records(export(16, ExportKind.VOTES))).isEmpty();
    }
}

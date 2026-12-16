package com.isslab.se_form_backend.audit;

import ch.qos.logback.classic.*;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.core.FileAppender;
import com.isslab.se_form_backend.util.CourseTime;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.SQLException;
import java.time.*;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class WorkflowErrorReporterTest {
    @TempDir Path directory;

    @Test void writesSafeUtc8ContextAndDiagnosticStackToUtf8SinkWithoutExceptionPayloads() throws Exception {
        String secret = "SECRET-password-token-hash-comment";
        String logged = capture(reporter -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("助教", null, List.of()));
            reporter.report("conclude", 14, "R001", new IllegalStateException(secret,
                    new SQLException("Bearer " + secret, "23505")));
        });
        assertThat(logged).contains("2026-12-14T00:00:00+08:00", "operation=conclude", "week=14", "actor=助教",
                "record=R001", "result=failed", "code=INTERNAL_ERROR", "java.lang.IllegalStateException",
                "java.sql.SQLException", "sqlState=23505", "WorkflowErrorReporterTest");
        assertThat(logged).doesNotContain(secret, "Bearer");
    }

    @Test void expectedRejectionsUseWarningCodeWithoutRawMessagesOrUnexpectedFailureTrace() throws Exception {
        String logged = capture(reporter -> reporter.report("overrideReviewer", 14, "bad\nidentifier",
                new AccountProblem(HttpStatus.UNPROCESSABLE_ENTITY, "OVERRIDE_NOT_ELIGIBLE", "RAW-private-comment")));
        assertThat(logged).contains("WARN", "result=rejected", "code=OVERRIDE_NOT_ELIGIBLE", "record=<invalid-id>");
        assertThat(logged).doesNotContain("RAW-private-comment", "diagnostics=", "INTERNAL_ERROR");
    }

    @Test void exportFailureIncludesKindWeekAndSafeCauseWithoutPrivatePathOrPayload() throws Exception {
        String logged = capture(reporter -> reporter.reportExport("submissions", 14,
                new java.io.IOException("SECRET-path-password-comment", new SQLException("SECRET SQL", "08006"))));
        assertThat(logged).contains("ERROR", "operation=export", "kind=submissions", "week=14", "code=EXPORT_FAILED",
                "java.io.IOException", "java.sql.SQLException", "sqlState=08006", "2026-12-14T00:00:00+08:00");
        assertThat(logged).doesNotContain("SECRET");
    }

    private String capture(java.util.function.Consumer<WorkflowErrorReporter> action) throws Exception {
        var context = (LoggerContext) LoggerFactory.getILoggerFactory();
        var logger = (Logger) LoggerFactory.getLogger(WorkflowErrorReporter.class);
        var path = directory.resolve("workflow.log");
        var encoder = new PatternLayoutEncoder();
        encoder.setContext(context); encoder.setCharset(StandardCharsets.UTF_8); encoder.setPattern("%level %msg%n"); encoder.start();
        var sink = new FileAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        sink.setContext(context); sink.setFile(path.toString()); sink.setEncoder(encoder); sink.start();
        var oldLevel = logger.getLevel(); logger.setLevel(Level.INFO); logger.addAppender(sink);
        try {
            action.accept(new WorkflowErrorReporter(new CourseTime(Clock.fixed(Instant.parse("2026-12-13T16:00:00Z"), ZoneOffset.UTC))));
        } finally {
            logger.detachAppender(sink); sink.stop(); encoder.stop(); logger.setLevel(oldLevel); SecurityContextHolder.clearContext();
        }
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}

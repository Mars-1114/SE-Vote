package com.isslab.se_form_backend.audit;

import com.isslab.se_form_backend.util.CourseTime;
import com.isslab.se_form_backend.web.account.AccountProblem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Shared synchronous boundary; logs survive workflow rollback. File configuration is T10. */
@Slf4j
@Component
public class WorkflowErrorReporter {
    private final CourseTime time;

    public WorkflowErrorReporter(CourseTime time) { this.time = time; }

    public void report(String operation, int week, String recordId, RuntimeException failure) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth != null && auth.isAuthenticated() ? identifier(auth.getName()) : "system";
        if (failure instanceof AccountProblem problem) {
            log.warn("time={} operation={} week={} actor={} record={} result=rejected code={}",
                    time.submissionTimestamp(), operation, week, actor, identifier(recordId), problem.code());
        } else {
            // Exception messages/SQL values can contain credentials, tokens or comments: never log them.
            log.error("time={} operation={} week={} actor={} record={} result=failed code=INTERNAL_ERROR diagnostics={}",
                    time.submissionTimestamp(), operation, week, actor, identifier(recordId), safeTrace(failure));
        }
    }

    private static String identifier(String value) {
        return value == null ? "-" : value.matches("[\\p{L}\\p{N}_.-]{1,255}") ? value : "<invalid-id>";
    }

    private static String safeTrace(Throwable failure) {
        StringBuilder result = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int depth = 0; failure != null && depth < 6 && seen.add(failure); depth++, failure = failure.getCause()) {
            if (depth > 0) result.append(" caused-by ");
            result.append(failure.getClass().getName());
            if (failure instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().matches("[A-Z0-9]{5}")) {
                result.append(" sqlState=").append(sql.getSQLState());
            }
            var frames = failure.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, 25); i++) result.append(" at ").append(frames[i]);
        }
        return result.toString();
    }
}

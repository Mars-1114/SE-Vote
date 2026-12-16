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
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Shared synchronous boundary for workflow and HTTP failures; no raw payloads/exception messages. */
@Slf4j
@Component
public class WorkflowErrorReporter {
    private final CourseTime time;

    public WorkflowErrorReporter(CourseTime time) { this.time = time; }

    /** Export paths and exception messages may contain sensitive data: emit only sanitized diagnostics. */
    public void reportExport(String kind, int week, Throwable failure) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth != null && auth.isAuthenticated() ? identifier(auth.getName()) : "system";
        log.error("time={} operation=export kind={} week={} actor={} result=failed code=EXPORT_FAILED route={} diagnostics={}",
                time.submissionTimestamp(), kind, week, actor, currentRoute(), safeTrace(failure));
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            attrs.getRequest().setAttribute(ApiAuditFilter.REPORTED, true);
        }
    }

    public void report(String operation, int week, String recordId, RuntimeException failure) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth != null && auth.isAuthenticated() ? identifier(auth.getName()) : "system";
        if (failure instanceof AccountProblem problem) {
            log.warn("time={} operation={} week={} actor={} record={} result=rejected code={} route={}",
                    time.submissionTimestamp(), operation, week, actor, identifier(recordId), problem.code(), currentRoute());
        } else {
            // Exception messages/SQL values can contain credentials, tokens or comments: never log them.
            log.error("time={} operation={} week={} actor={} record={} result=failed code=INTERNAL_ERROR route={} diagnostics={}",
                    time.submissionTimestamp(), operation, week, actor, identifier(recordId), currentRoute(), safeTrace(failure));
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) attrs.getRequest().setAttribute(ApiAuditFilter.REPORTED, true);
    }

    public void reportHttp(HttpServletRequest request, int status, String code, Throwable failure) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth != null && auth.isAuthenticated() ? identifier(auth.getName()) : "anonymous";
        var vars = ApiAuditFilter.variables(request);
        Object week = vars.get("week");
        String safeWeek = week != null && week.toString().matches("[0-9]{1,10}") ? week.toString() : "-";
        Object record = null;
        for (String key : new String[]{"studentId", "reviewerId", "presenterId"}) if (vars.containsKey(key)) record = vars.get(key);
        String message = "time={} operation=http route={} method={} week={} actor={} record={} status={} result={} code={} diagnostics={}";
        Object[] values = {time.submissionTimestamp(), ApiAuditFilter.route(request), request.getMethod(), safeWeek,
                actor, identifier(record == null ? null : record.toString()), status, status >= 500 ? "failed" : "rejected", code,
                status >= 500 && failure != null ? safeTrace(failure) : "-"};
        if (status >= 500) log.error(message, values); else log.warn(message, values);
        request.setAttribute(ApiAuditFilter.REPORTED, true);
    }

    private static String currentRoute() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs ? ApiAuditFilter.route(attrs.getRequest()) : "-";
    }

    private static String identifier(String value) {
        if (value != null && (value.regionMatches(true, 0, "Bearer", 0, 6)
                || value.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))) return "<redacted-id>";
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

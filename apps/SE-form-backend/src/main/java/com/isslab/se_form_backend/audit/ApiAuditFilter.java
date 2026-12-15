package com.isslab.se_form_backend.audit;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import java.io.IOException;
import java.util.Map;

/** One error event after handling, including security failures and rolled-back transactions. */
public class ApiAuditFilter extends OncePerRequestFilter {
    public static final String REPORTED = ApiAuditFilter.class.getName() + ".reported";
    public static final String FAILURE = ApiAuditFilter.class.getName() + ".failure";
    public static final String CODE = ApiAuditFilter.class.getName() + ".code";
    private final WorkflowErrorReporter reporter;
    public ApiAuditFilter(WorkflowErrorReporter reporter) { this.reporter = reporter; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) { return !request.getRequestURI().startsWith("/api/"); }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        try { chain.doFilter(request, response); }
        catch (IOException | ServletException | RuntimeException failure) { request.setAttribute(FAILURE, failure); throw failure; }
        finally {
            var failure = (Throwable) request.getAttribute(FAILURE);
            int status = failure != null && response.getStatus() < 400 ? 500 : response.getStatus();
            if (status >= 400 && !Boolean.TRUE.equals(request.getAttribute(REPORTED))) {
                String code = (String) request.getAttribute(CODE);
                if (code == null) code = switch (status) {
                    case 401 -> "UNAUTHENTICATED"; case 403 -> "FORBIDDEN"; case 404 -> "NOT_FOUND";
                    case 405 -> "METHOD_NOT_ALLOWED"; default -> status >= 500 ? "INTERNAL_ERROR" : "INVALID_REQUEST";
                };
                reporter.reportHttp(request, status, code, failure);
            }
        }
    }
    public static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? "/api/<unmatched>" : pattern.toString();
    }
    public static Map<?, ?> variables(HttpServletRequest request) {
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        return vars instanceof Map<?, ?> map ? map : Map.of();
    }
}

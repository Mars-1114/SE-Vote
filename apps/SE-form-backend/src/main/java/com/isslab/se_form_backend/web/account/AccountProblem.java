package com.isslab.se_form_backend.web.account;

import org.springframework.http.HttpStatus;
import java.util.List;
import java.util.Map;

public class AccountProblem extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final List<Map<String, Object>> details;

    public AccountProblem(HttpStatus status, String code, String message) {
        this(status, code, message, List.of());
    }

    public AccountProblem(HttpStatus status, String code, String message, List<Map<String, Object>> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = List.copyOf(details);
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
    public List<Map<String, Object>> details() { return details; }

    public static AccountProblem invalid(String field, String reason) {
        return new AccountProblem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request.",
                List.of(Map.of("field", field, "reason", reason)));
    }

    public static AccountProblem notFound() {
        return new AccountProblem(HttpStatus.NOT_FOUND, "NOT_FOUND", "Account record not found.");
    }
}

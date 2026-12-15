package com.isslab.se_form_backend.web;

import com.isslab.se_form_backend.audit.ApiAuditFilter;
import com.isslab.se_form_backend.web.account.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.util.List;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handle(Exception failure, HttpServletRequest request) {
        int status; String code;
        if (failure instanceof AccountProblem problem) {
            status = problem.status().value(); code = problem.code();
            annotate(request, code, failure);
            return ResponseEntity.status(status).body(AccountErrors.body(code, problem.getMessage(), problem.details()));
        } else if (failure instanceof AccessDeniedException) { status = 403; code = "FORBIDDEN"; }
        else if (failure instanceof NoResourceFoundException) { status = 404; code = "NOT_FOUND"; }
        else if (failure instanceof HttpRequestMethodNotSupportedException) { status = 405; code = "METHOD_NOT_ALLOWED"; }
        else if (failure instanceof HttpMessageNotReadableException || failure instanceof MissingServletRequestPartException
                || failure instanceof org.springframework.web.bind.MissingServletRequestParameterException) { status = 400; code = "INVALID_REQUEST"; }
        else if (failure instanceof MultipartException) { status = 400; code = "INVALID_CSV"; }
        else if (failure instanceof ErrorResponse error && error.getStatusCode().is4xxClientError()) {
            status = error.getStatusCode().value(); code = "INVALID_REQUEST";
        } else { status = 500; code = "INTERNAL_ERROR"; }
        annotate(request, code, failure);
        return ResponseEntity.status(status).body(AccountErrors.body(code, "", List.of()));
    }
    private static void annotate(HttpServletRequest request, String code, Throwable failure) {
        request.setAttribute(ApiAuditFilter.CODE, code);
        request.setAttribute(ApiAuditFilter.FAILURE, failure);
    }
}

package com.isslab.se_form_backend.web.account;

import com.isslab.se_form_backend.controller.AuthController;
import com.isslab.se_form_backend.controller.PasswordController;
import com.isslab.se_form_backend.controller.StudentController;
import com.isslab.se_form_backend.controller.WeeklyBallotController;
import com.isslab.se_form_backend.controller.AttendanceController;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import java.util.List;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {AuthController.class, PasswordController.class, StudentController.class,
        WeeklyBallotController.class, AttendanceController.class})
public class AccountExceptionHandler {
    @ExceptionHandler(AccountProblem.class)
    public ResponseEntity<?> problem(AccountProblem ex) {
        return ResponseEntity.status(ex.status()).body(AccountErrors.body(ex.code(), ex.getMessage(), ex.details()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class, org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    public ResponseEntity<?> malformed(Exception ex) {
        return ResponseEntity.badRequest().body(AccountErrors.body("INVALID_REQUEST", "Malformed or missing request body/parameter.", List.of()));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<?> multipart(MultipartException ex) {
        return ResponseEntity.badRequest().body(AccountErrors.body("INVALID_CSV", "Invalid roster upload.", List.of()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> forbidden(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(AccountErrors.body("FORBIDDEN", "Access denied.", List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unexpected(Exception ex) {
        if (ex instanceof org.springframework.web.ErrorResponse error && error.getStatusCode().is4xxClientError()) {
            return ResponseEntity.status(error.getStatusCode())
                    .body(AccountErrors.body("INVALID_REQUEST", "Unsupported API request.", List.of()));
        }
        log.error("API operation failed ({})", ex.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(AccountErrors.body("INTERNAL_ERROR", "API operation failed.", List.of()));
    }
}

package com.isslab.se_form_backend.web.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import java.io.IOException;
import java.util.List;
import java.util.Map;

public final class AccountErrors {
    private AccountErrors() { }

    public static Map<String, Object> body(String code, String message, List<Map<String, Object>> details) {
        return Map.of("error", Map.of("code", code, "message", message, "details", details));
    }

    public static void write(ObjectMapper mapper, HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getWriter(), body(code, message, List.of()));
    }
}

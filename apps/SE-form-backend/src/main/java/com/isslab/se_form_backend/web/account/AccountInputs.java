package com.isslab.se_form_backend.web.account;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Validate JSON without Jackson coercing numeric IDs or string booleans. */
public final class AccountInputs {
    private AccountInputs() { }

    public static void object(JsonNode body, String... allowed) {
        if (body == null || !body.isObject()) throw AccountProblem.invalid("body", "must be a JSON object");
        Set<String> fields = Set.of(allowed);
        body.fieldNames().forEachRemaining(field -> {
            if (!fields.contains(field)) throw AccountProblem.invalid(field, "unknown or read-only field");
        });
    }

    public static String string(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isTextual()) throw AccountProblem.invalid(field, "must be a non-null string");
        return nonblank(value.textValue(), field);
    }

    public static String nonblank(String value, String field) {
        if (value == null || value.isBlank()) throw AccountProblem.invalid(field, "must not be blank");
        return value;
    }

    public static StudentProfile profile(JsonNode body) {
        object(body, "studentId", "name", "classType", "email");
        if (!body.has("classType") || !body.get("classType").isBoolean()) {
            throw AccountProblem.invalid("classType", "must be a JSON boolean");
        }
        return validate(new StudentProfile(string(body, "studentId"), string(body, "name"),
                body.get("classType").booleanValue(), string(body, "email")));
    }

    public static StudentProfile validate(StudentProfile profile) {
        if (profile == null) throw AccountProblem.invalid("body", "must contain a profile");
        bounded(profile.studentId(), "studentId");
        bounded(profile.name(), "name");
        bounded(profile.email(), "email");
        if (profile.classType() == null) throw AccountProblem.invalid("classType", "must be a boolean");
        return profile;
    }

    public static String bounded(String value, String field) {
        nonblank(value, field);
        if (value.length() > 255) throw AccountProblem.invalid(field, "must not exceed 255 characters");
        return value;
    }

    public static String newPassword(String password) {
        nonblank(password, "newPassword");
        if (password.length() < 6) throw AccountProblem.invalid("newPassword", "must contain at least 6 characters");
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw AccountProblem.invalid("newPassword", "exceeds BCrypt's 72-byte limit");
        }
        return password;
    }
}

package com.isslab.se_form_backend.web.ballot;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.web.account.AccountInputs;
import com.isslab.se_form_backend.web.account.AccountProblem;

/** Presence flags distinguish omitted fields from the explicit nulls required in roll call. */
public record BallotRequest(String bestPresenterId, String worstPresenterId, String comment,
                            boolean hasBest, boolean hasWorst) {
    public static BallotRequest parse(JsonNode body) {
        AccountInputs.object(body, "bestPresenterId", "worstPresenterId", "comment");
        String comment = "";
        if (body.has("comment")) {
            if (!body.get("comment").isTextual()) {
                throw AccountProblem.invalid("comment", "must be a non-null string");
            }
            comment = body.get("comment").textValue();
            if (comment.length() > 200) {
                throw AccountProblem.invalid("comment", "must not exceed 200 UTF-16 code units");
            }
        }
        return new BallotRequest(choice(body, "bestPresenterId"), choice(body, "worstPresenterId"),
                comment, body.has("bestPresenterId"), body.has("worstPresenterId"));
    }

    private static String choice(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) return null;
        return AccountInputs.bounded(AccountInputs.string(body, field), field);
    }
}

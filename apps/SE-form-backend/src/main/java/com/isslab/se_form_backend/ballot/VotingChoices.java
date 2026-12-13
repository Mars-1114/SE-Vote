package com.isslab.se_form_backend.ballot;

import com.isslab.se_form_backend.web.account.AccountProblem;
import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Compact A/C choices; B is derived only over the common participating set. */
public record VotingChoices(String bestPresenterId, String worstPresenterId) {
    public enum Rating { A, B, C }

    public void validate(List<String> participatingIds) {
        if (ClassMode.forPresenterCount(participatingIds.size()) != ClassMode.VOTING
                || participatingIds.stream().distinct().count() != participatingIds.size()) {
            throw new IllegalStateException("A voting ballot requires two to four distinct presenters");
        }
        if (bestPresenterId == null || !participatingIds.contains(bestPresenterId)) {
            throw invalid("bestPresenterId", "must identify a participating presenter in this week");
        }
        if (worstPresenterId == null || !participatingIds.contains(worstPresenterId)) {
            throw invalid("worstPresenterId", "must identify a participating presenter in this week");
        }
        if (Objects.equals(bestPresenterId, worstPresenterId)) {
            throw invalid("worstPresenterId", "must differ from bestPresenterId");
        }
    }

    public Map<String, Rating> ratings(List<String> participatingIds) {
        validate(participatingIds);
        Map<String, Rating> result = new LinkedHashMap<>();
        for (String id : participatingIds) {
            result.put(id, id.equals(bestPresenterId) ? Rating.A : id.equals(worstPresenterId) ? Rating.C : Rating.B);
        }
        return Collections.unmodifiableMap(result);
    }

    public static AccountProblem invalid(String field, String reason) {
        return new AccountProblem(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_BALLOT", "Invalid ballot choices.",
                List.of(Map.of("field", field, "reason", reason)));
    }
}

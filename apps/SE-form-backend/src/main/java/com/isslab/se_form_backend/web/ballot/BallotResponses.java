package com.isslab.se_form_backend.web.ballot;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.persistence.entity.FormSubmissionEntity;

import java.time.OffsetDateTime;
import java.util.List;

public final class BallotResponses {
    private BallotResponses() { }

    public record Reviewer(String reviewerId, Boolean isQualified) { }
    public record Presenter(String presenterId, String presenterName, Integer presentOrder) { }
    public record Context(int week, ClassMode mode, Reviewer reviewer, boolean canSubmit,
                          List<Presenter> presenters, Submission submission) { }
    public record Submissions(int week, List<Submission> items) { }
    public record Submission(String reviewerId, Integer week, String bestPresenterId, String worstPresenterId,
                             String comment,
                             @JsonFormat(pattern = "uuuu-MM-dd'T'HH:mm:ssXXX") OffsetDateTime submissionDateTime) {
        public static Submission from(FormSubmissionEntity row) {
            return new Submission(row.getReviewerId(), row.getWeek(), row.getBestPresenterId(),
                    row.getWorstPresenterId(), row.getComment(), row.getSubmissionDateTime());
        }
    }
}

package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.web.attendance.AttendanceResults;

/** Internal service handoff. T10 adds public DTOs/display formatting without rounding storage. */
public final class WeeklyGradingResults {
    private WeeklyGradingResults() { }

    public record Conclusion(int week, ClassMode mode, int reviewerAbsencesCreated,
                             int reviewerGradeRowsWritten, int presenterGradeRowsWritten) { }
    public record Recalculation(int week, ClassMode mode, int presenterGradeRowsWritten) { }
    public record ReviewerGrade(String reviewerId, int week, Double supportA, Double supportC, Double grade) {
        public static ReviewerGrade from(ReviewerGradeEntity row) {
            return new ReviewerGrade(row.getReviewerId(), row.getWeek(), row.getSupportA(), row.getSupportC(), row.getGrade());
        }
    }
    public record PresenterGrade(String presenterId, int week, Double grade) {
        public static PresenterGrade from(PresenterGradeEntity row) {
            return new PresenterGrade(row.getPresenterId(), row.getWeek(), row.getGrade());
        }
    }
    public record OverrideResult(int week, ReviewerGrade reviewerGrade, int presenterGradesRecalculated) { }
    public record Leave(AttendanceResults.Absence absence, AttendanceResults.Qualification reviewer,
                        ReviewerGrade reviewerGrade, PresenterGrade presenterGrade) { }
}

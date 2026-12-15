package com.isslab.se_form_backend.web;

import com.isslab.se_form_backend.grading.WeeklyGradingResults;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class GradeViews {
    private GradeViews() { }
    public static String display(Double grade) {
        return grade == null ? null : BigDecimal.valueOf(grade).setScale(1, RoundingMode.HALF_UP).toPlainString();
    }
    public record Reviewer(String reviewerId, int week, Double supportA, Double supportC, Double grade, String gradeDisplay) { }
    public record Presenter(String presenterId, int week, Double grade, String gradeDisplay) { }
    public static Reviewer reviewer(WeeklyGradingResults.ReviewerGrade grade) {
        return grade == null ? null : new Reviewer(grade.reviewerId(), grade.week(), grade.supportA(), grade.supportC(), grade.grade(), display(grade.grade()));
    }
    public static Presenter presenter(WeeklyGradingResults.PresenterGrade grade) {
        return grade == null ? null : new Presenter(grade.presenterId(), grade.week(), grade.grade(), display(grade.grade()));
    }
}

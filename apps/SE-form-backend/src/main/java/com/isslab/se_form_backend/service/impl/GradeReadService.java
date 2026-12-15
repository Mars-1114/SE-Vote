package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.grading.WeeklyGradingResults;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.web.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class GradeReadService {
    private final ReviewerGradeRepository reviewers;
    private final PresenterGradeRepository presenters;
    private final PresenterRepository schedule;
    public GradeReadService(ReviewerGradeRepository reviewers, PresenterGradeRepository presenters, PresenterRepository schedule) {
        this.reviewers = reviewers; this.presenters = presenters; this.schedule = schedule;
    }
    public record ReviewerGrades(int week, List<GradeViews.Reviewer> items) { }
    public record PresenterGrades(int week, List<GradeViews.Presenter> items) { }
    public ReviewerGrades reviewers(int week) {
        WeekInput.requireValid(week);
        return new ReviewerGrades(week, reviewers.findAllByWeekOrderByReviewerIdAsc(week).stream()
                .map(WeeklyGradingResults.ReviewerGrade::from).map(GradeViews::reviewer).toList());
    }
    public PresenterGrades presenters(int week) {
        WeekInput.requireValid(week);
        var grades = presenters.findAllByWeek(week).stream().collect(Collectors.toMap(row -> row.getPresenterId(), Function.identity()));
        return new PresenterGrades(week, schedule.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(week).stream()
                .filter(row -> grades.containsKey(row.getPresenterId()))
                .map(row -> WeeklyGradingResults.PresenterGrade.from(grades.get(row.getPresenterId())))
                .map(GradeViews::presenter).toList());
    }
}

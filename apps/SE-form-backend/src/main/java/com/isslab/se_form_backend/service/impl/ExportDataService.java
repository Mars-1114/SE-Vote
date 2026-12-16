package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.export.ExportKind;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.web.GradeViews;
import com.isslab.se_form_backend.web.WeekInput;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.*;

/** Materialize one read-only snapshot before any filesystem work. No grading or credential reads. */
@Service
public class ExportDataService {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX", Locale.ROOT);
    private final ReviewerGradeRepository reviewerGrades;
    private final PresenterGradeRepository presenterGrades;
    private final FormSubmissionRepository submissions;
    private final AbsenceRepository absences;
    private final ClassParticipationService participation;

    public ExportDataService(ReviewerGradeRepository reviewerGrades, PresenterGradeRepository presenterGrades,
                             FormSubmissionRepository submissions, AbsenceRepository absences,
                             ClassParticipationService participation) {
        this.reviewerGrades = reviewerGrades;
        this.presenterGrades = presenterGrades;
        this.submissions = submissions;
        this.absences = absences;
        this.participation = participation;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<List<?>> snapshot(int week, ExportKind kind) {
        WeekInput.requireValid(week);
        List<List<?>> rows = new ArrayList<>();
        switch (kind) {
            case REVIEWER_GRADES -> reviewerGrades.findAllByWeekOrderByReviewerIdAsc(week).forEach(row ->
                    rows.add(Arrays.asList(week, row.getReviewerId(), decimal(row.getSupportA()),
                            decimal(row.getSupportC()), GradeViews.display(row.getGrade()))));
            case PRESENTER_GRADES -> presenterGrades.findAllByWeek(week).stream()
                    .sorted(Comparator.comparingInt((com.isslab.se_form_backend.persistence.entity.PresenterGradeEntity row) ->
                            row.getPresenter().getPresentOrder()).thenComparing(row -> row.getPresenterId()))
                    .forEach(row -> rows.add(Arrays.asList(week, row.getPresenterId(), GradeViews.display(row.getGrade()))));
            case SUBMISSIONS -> submissions.findAllByWeekOrderByReviewerIdAsc(week).forEach(row ->
                    rows.add(Arrays.asList(week, row.getReviewerId(), row.getBestPresenterId(), row.getWorstPresenterId(),
                            row.getComment(), row.getSubmissionDateTime().format(TIMESTAMP))));
            case ABSENCES -> absences.findAllByWeekOrderByStudentIdAsc(week).forEach(row ->
                    rows.add(List.of(week, row.getStudentId(), row.getLeave().toString())));
            case VOTES -> {
                var current = participation.forWeek(week);
                if (current.mode() == ClassMode.VOTING) {
                    var ids = current.presenters().stream().map(row -> row.getPresenterId()).toList();
                    for (var ballot : submissions.findAllByWeekOrderByReviewerIdAsc(week)) {
                        // Only valid stored voting ballots expand; roll-call/null or stale choices do not.
                        if (ballot.getBestPresenterId() == null || ballot.getWorstPresenterId() == null
                                || !ids.contains(ballot.getBestPresenterId()) || !ids.contains(ballot.getWorstPresenterId())
                                || Objects.equals(ballot.getBestPresenterId(), ballot.getWorstPresenterId())) continue;
                        var ratings = new VotingChoices(ballot.getBestPresenterId(), ballot.getWorstPresenterId()).ratings(ids);
                        ratings.forEach((presenterId, rating) -> rows.add(List.of(week, ballot.getReviewerId(), presenterId, rating.name())));
                    }
                }
            }
        }
        return List.copyOf(rows);
    }

    private static String decimal(Double value) { return value == null ? null : Double.toString(value); }
}

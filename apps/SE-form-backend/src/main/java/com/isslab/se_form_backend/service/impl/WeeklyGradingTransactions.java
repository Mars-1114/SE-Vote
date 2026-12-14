package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.ballot.*;
import com.isslab.se_form_backend.config.GradingProperties;
import com.isslab.se_form_backend.grading.*;
import com.isslab.se_form_backend.grading.WeeklyGradingResults.*;
import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.persistence.entity.id.*;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Transactional worker for WeeklyGradingService. No HTTP endpoints or lifecycle state. */
@Service
@Transactional
public class WeeklyGradingTransactions {
    private final AttendanceService attendance;
    private final ClassParticipationService participation;
    private final ReviewerRepository reviewers;
    private final PresenterRepository presenters;
    private final AbsenceRepository absences;
    private final FormSubmissionRepository submissions;
    private final ReviewerGradeRepository reviewerGrades;
    private final PresenterGradeRepository presenterGrades;
    private final ReviewerSupportCalculator support;
    private final PresenterScoreCalculator presenterScore;

    public WeeklyGradingTransactions(AttendanceService attendance, ClassParticipationService participation,
            ReviewerRepository reviewers, PresenterRepository presenters, AbsenceRepository absences,
            FormSubmissionRepository submissions, ReviewerGradeRepository reviewerGrades,
            PresenterGradeRepository presenterGrades, ReviewerSupportCalculator support, PresenterScoreCalculator presenterScore) {
        this.attendance = attendance; this.participation = participation; this.reviewers = reviewers;
        this.presenters = presenters; this.absences = absences; this.submissions = submissions;
        this.reviewerGrades = reviewerGrades; this.presenterGrades = presenterGrades;
        this.support = support; this.presenterScore = presenterScore;
    }

    public Conclusion conclude(int week) {
        var schedule = lockWeek(week);
        var pass = attendance.recordReviewerAttendance(week);
        var current = participation.forWeek(week);
        List<ReviewerGradeEntity> grades = new ArrayList<>();
        if (current.mode() != ClassMode.NO_CLASS) {
            var existingGrades = reviewerGrades.findAllByWeekOrderByReviewerIdAsc(week).stream()
                    .collect(Collectors.toMap(ReviewerGradeEntity::getReviewerId, Function.identity()));
            var ballots = ballotMap(week);
            var ids = ids(current);
            List<ReviewerSupportCalculator.Ballot> eligible = new ArrayList<>();
            for (var row : pass.reviewers()) {
                String id = row.reviewer().reviewerId();
                Double direct;
                if (!row.reviewer().isQualified()) direct = 0.0;
                else if (row.absence() != null) direct = row.absence().leave() ? null : 75.0;
                else if (current.mode() == ClassMode.ROLL_CALL) direct = 100.0;
                else {
                    eligible.add(new ReviewerSupportCalculator.Ballot(id, votingChoices(ballots.get(id), ids)));
                    continue;
                }
                grades.add(reviewerGrade(existingGrades, id, week, null, null, direct));
            }
            if (current.mode() == ClassMode.VOTING) {
                for (var result : support.calculate(ids, eligible)) {
                    grades.add(reviewerGrade(existingGrades, result.reviewerId(), week,
                            result.supportA(), result.supportC(), result.grade()));
                }
            }
            reviewerGrades.saveAllAndFlush(grades);
        }
        int written = writePresenters(week, schedule, current);
        return new Conclusion(week, current.mode(), pass.reviewerAbsencesCreated(), grades.size(), written);
    }

    public Leave approveLeave(String studentId, int week) {
        AccountInputs.bounded(studentId, "studentId");
        lockWeek(week);
        var approval = attendance.approveLeave(studentId, week);
        ReviewerGrade reviewerResult = null;
        PresenterGrade presenterResult = null;
        if (approval.reviewer() != null) {
            var row = reviewerGrades.findById(new ReviewerWeekId(studentId, week)).orElse(null);
            if (row != null) {
                row.setSupportA(null); row.setSupportC(null);
                row.setGrade(approval.reviewer().isQualified() ? null : 0.0);
                reviewerResult = ReviewerGrade.from(reviewerGrades.saveAndFlush(row));
            }
        } else {
            var row = presenterGrades.findById(new PresenterWeekId(studentId, week)).orElse(null);
            if (row != null) {
                row.setGrade(null);
                presenterResult = PresenterGrade.from(presenterGrades.saveAndFlush(row));
            }
        }
        return new Leave(approval.absence(), approval.reviewer(), reviewerResult, presenterResult);
    }

    public OverrideResult overrideReviewer(String reviewerId, int week) {
        AccountInputs.bounded(reviewerId, "reviewerId");
        var schedule = lockWeek(week);
        var row = reviewerGrades.findById(new ReviewerWeekId(reviewerId, week)).orElseThrow(AccountProblem::notFound);
        var current = participation.forWeek(week);
        var reviewer = reviewers.findById(reviewerId).orElseThrow(AccountProblem::notFound);
        var ballot = submissions.findById(new ReviewerWeekId(reviewerId, week)).orElse(null);
        if (current.mode() != ClassMode.VOTING || !reviewer.getIsQualified()
                || absences.existsById(new StudentWeekId(reviewerId, week)) || !validVotingBallot(ballot, ids(current))
                || !validSupports(row) || (row.getGrade() == null || (row.getGrade() != 60.0 && row.getGrade() != 100.0))) {
            throw ineligible();
        }
        if (row.getGrade() == 100.0) return new OverrideResult(week, ReviewerGrade.from(row), 0);
        if ((row.getSupportA() + row.getSupportC()) / 2 > GradingProperties.REVIEWER_THRESHOLD) throw ineligible();
        row.setGrade(100.0);
        reviewerGrades.saveAndFlush(row);
        writePresenters(week, schedule, current);
        return new OverrideResult(week, ReviewerGrade.from(row), current.presenters().size());
    }

    public Recalculation recalculatePresenters(int week) {
        var schedule = lockWeek(week);
        var current = participation.forWeek(week);
        return new Recalculation(week, current.mode(), writePresenters(week, schedule, current));
    }

    private List<PresenterEntity> lockWeek(int week) {
        WeekInput.requireValid(week);
        // Stable lock order shared with attendance/submission; protects initial grade upserts too.
        reviewers.findAllForAttendance();
        return presenters.findForGrading(week);
    }

    private int writePresenters(int week, List<PresenterEntity> schedule, ClassParticipationService.Participation current) {
        Map<String, Double> calculated = new HashMap<>();
        if (current.mode() == ClassMode.VOTING) {
            var grades = reviewerGrades.findAllByWeekOrderByReviewerIdAsc(week).stream()
                    .collect(Collectors.toMap(ReviewerGradeEntity::getReviewerId, Function.identity()));
            if (grades.isEmpty() || reviewers.findAll().stream().anyMatch(r -> !grades.containsKey(r.getReviewerId()))) {
                throw new AccountProblem(HttpStatus.CONFLICT, "GRADING_NOT_READY", "Voting reviewer grades are not ready.");
            }
            var ballots = ballotMap(week);
            List<PresenterScoreCalculator.FinalBallot> finalBallots = new ArrayList<>();
            for (var grade : grades.values()) {
                if (grade.getGrade() != null && grade.getGrade() == 100.0) {
                    finalBallots.add(new PresenterScoreCalculator.FinalBallot(grade.getReviewerId(),
                            votingChoices(ballots.get(grade.getReviewerId()), ids(current)), grade.getGrade()));
                }
            }
            for (var result : presenterScore.calculate(ids(current), finalBallots).presenters()) {
                calculated.put(result.presenterId(), result.grade());
            }
        } else if (current.mode() == ClassMode.ROLL_CALL) {
            calculated.put(current.presenters().getFirst().getPresenterId(), 100.0);
        }
        var absent = absences.findAllByWeekOrderByStudentIdAsc(week).stream()
                .collect(Collectors.toMap(AbsenceEntity::getStudentId, Function.identity()));
        var existing = presenterGrades.findAllByWeek(week).stream()
                .collect(Collectors.toMap(PresenterGradeEntity::getPresenterId, Function.identity()));
        List<PresenterGradeEntity> rows = new ArrayList<>();
        for (var presenter : schedule) {
            String id = presenter.getPresenterId();
            Double grade;
            if (absent.containsKey(id)) grade = absent.get(id).getLeave() ? null : 0.0;
            else if (calculated.containsKey(id)) grade = calculated.get(id);
            else throw new IllegalStateException("Scheduled presenter has no applicable result");
            var row = existing.get(id);
            if (row == null) row = PresenterGradeEntity.builder().presenterId(id).week(week).build();
            row.setGrade(grade);
            rows.add(row);
        }
        presenterGrades.saveAllAndFlush(rows);
        return rows.size();
    }

    private Map<String, FormSubmissionEntity> ballotMap(int week) {
        return submissions.findAllByWeekOrderByReviewerIdAsc(week).stream()
                .collect(Collectors.toMap(FormSubmissionEntity::getReviewerId, Function.identity()));
    }
    private static ReviewerGradeEntity reviewerGrade(Map<String, ReviewerGradeEntity> existing, String id,
            int week, Double supportA, Double supportC, Double grade) {
        var row = existing.get(id);
        if (row == null) row = ReviewerGradeEntity.builder().reviewerId(id).week(week).build();
        row.setSupportA(supportA); row.setSupportC(supportC); row.setGrade(grade);
        return row;
    }
    private static List<String> ids(ClassParticipationService.Participation current) {
        return current.presenters().stream().map(PresenterEntity::getPresenterId).toList();
    }
    private static VotingChoices votingChoices(FormSubmissionEntity ballot, List<String> ids) {
        if (!validVotingBallot(ballot, ids)) throw new IllegalStateException("Eligible reviewer requires a valid same-week voting ballot");
        return new VotingChoices(ballot.getBestPresenterId(), ballot.getWorstPresenterId());
    }
    private static boolean validVotingBallot(FormSubmissionEntity ballot, List<String> ids) {
        return ballot != null && ballot.getBestPresenterId() != null && ballot.getWorstPresenterId() != null
                && !ballot.getBestPresenterId().equals(ballot.getWorstPresenterId())
                && ids.contains(ballot.getBestPresenterId()) && ids.contains(ballot.getWorstPresenterId());
    }
    private static boolean validSupports(ReviewerGradeEntity row) {
        return row.getSupportA() != null && row.getSupportC() != null && Double.isFinite(row.getSupportA())
                && Double.isFinite(row.getSupportC()) && row.getSupportA() >= 0 && row.getSupportA() <= 1
                && row.getSupportC() >= 0 && row.getSupportC() <= 1;
    }
    private static AccountProblem ineligible() {
        return new AccountProblem(HttpStatus.UNPROCESSABLE_ENTITY, "OVERRIDE_NOT_ELIGIBLE", "Reviewer is not eligible for this override.");
    }
}

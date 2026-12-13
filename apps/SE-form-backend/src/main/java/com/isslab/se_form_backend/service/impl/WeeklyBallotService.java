package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.util.CourseTime;
import com.isslab.se_form_backend.web.account.AccountProblem;
import com.isslab.se_form_backend.web.ballot.BallotRequest;
import com.isslab.se_form_backend.web.ballot.BallotResponses.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class WeeklyBallotService {
    private final ReviewerRepository reviewers;
    private final PresenterRepository presenters;
    private final AbsenceRepository absences;
    private final FormSubmissionRepository submissions;
    private final CourseTime time;

    public WeeklyBallotService(ReviewerRepository reviewers, PresenterRepository presenters, AbsenceRepository absences,
                               FormSubmissionRepository submissions, CourseTime time) {
        this.reviewers = reviewers;
        this.presenters = presenters;
        this.absences = absences;
        this.submissions = submissions;
        this.time = time;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Context context(String reviewerId, int week) {
        requireWeek(week);
        var reviewer = requireReviewer(reviewers.findById(reviewerId).orElseThrow(WeeklyBallotService::forbidden));
        var participating = participatingPresenters(week);
        var mode = ClassMode.forPresenterCount(participating.size());
        var stored = submissions.findById(new ReviewerWeekId(reviewerId, week)).map(Submission::from).orElse(null);
        return new Context(week, mode, new Reviewer(reviewerId, reviewer.getIsQualified()),
                reviewer.getIsQualified() && mode != ClassMode.NO_CLASS, participating, stored);
    }

    @Transactional
    public Submission submit(String reviewerId, int week, BallotRequest request) {
        requireWeek(week);
        var reviewer = requireReviewer(reviewers.findForSubmission(reviewerId).orElseThrow(WeeklyBallotService::forbidden));
        if (!reviewer.getIsQualified()) {
            throw new AccountProblem(HttpStatus.FORBIDDEN, "REVIEWER_DISQUALIFIED", "Reviewer is disqualified.");
        }
        var participating = participatingPresenters(week);
        var mode = ClassMode.forPresenterCount(participating.size());
        if (mode == ClassMode.NO_CLASS) {
            throw new AccountProblem(HttpStatus.CONFLICT, "NO_CLASS", "There are no participating presenters this week.");
        }
        if (mode == ClassMode.ROLL_CALL) {
            if (!request.hasBest() || request.bestPresenterId() != null) {
                throw VotingChoices.invalid("bestPresenterId", "must be explicitly null in roll call");
            }
            if (!request.hasWorst() || request.worstPresenterId() != null) {
                throw VotingChoices.invalid("worstPresenterId", "must be explicitly null in roll call");
            }
        } else {
            new VotingChoices(request.bestPresenterId(), request.worstPresenterId())
                    .validate(participating.stream().map(Presenter::presenterId).toList());
        }
        var row = FormSubmissionEntity.builder().reviewerId(reviewerId).week(week)
                .bestPresenterId(request.bestPresenterId()).worstPresenterId(request.worstPresenterId())
                .comment(request.comment()).submissionDateTime(time.submissionDateTime()).build();
        return Submission.from(submissions.saveAndFlush(row));
    }

    @Transactional(readOnly = true)
    public Submissions submissions(int week) {
        requireWeek(week);
        return new Submissions(week, submissions.findAllByWeekOrderByReviewerIdAsc(week).stream().map(Submission::from).toList());
    }

    private List<Presenter> participatingPresenters(int week) {
        // Any absence removes a presenter, even when leave is approved; always join on week.
        var absentIds = absences.findAllByWeekOrderByStudentIdAsc(week).stream()
                .map(AbsenceEntity::getStudentId).collect(Collectors.toSet());
        return presenters.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(week).stream()
                .filter(row -> !absentIds.contains(row.getPresenterId()))
                .map(row -> new Presenter(row.getPresenterId(), row.getStudent().getName(), row.getPresentOrder())).toList();
    }

    private ReviewerEntity requireReviewer(ReviewerEntity reviewer) {
        if (!Boolean.TRUE.equals(reviewer.getStudent().getClassType())) throw forbidden();
        return reviewer;
    }

    private static AccountProblem forbidden() {
        return new AccountProblem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Reviewer account required.");
    }

    private static void requireWeek(int week) {
        if (week <= 0) throw AccountProblem.invalid("week", "must be a positive integer");
    }
}

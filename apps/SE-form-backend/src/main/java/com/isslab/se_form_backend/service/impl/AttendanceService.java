package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.persistence.entity.ReviewerEntity;
import com.isslab.se_form_backend.persistence.entity.id.PresenterWeekId;
import com.isslab.se_form_backend.persistence.entity.id.StudentWeekId;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.AccountInputs;
import com.isslab.se_form_backend.web.account.AccountProblem;
import com.isslab.se_form_backend.web.attendance.AttendanceResults.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Attendance/qualification phase. T09 calls it before grading in the same transaction. */
@Service
public class AttendanceService {
    private final PresenterRepository presenters;
    private final ReviewerRepository reviewers;
    private final AbsenceRepository absences;
    private final FormSubmissionRepository submissions;
    private final ClassParticipationService participation;

    public AttendanceService(PresenterRepository presenters, ReviewerRepository reviewers, AbsenceRepository absences,
                             FormSubmissionRepository submissions, ClassParticipationService participation) {
        this.presenters = presenters;
        this.reviewers = reviewers;
        this.absences = absences;
        this.submissions = submissions;
        this.participation = participation;
    }

    @Transactional
    public Absence recordPresenterAbsence(String presenterId, int week) {
        WeekInput.requireValid(week);
        AccountInputs.bounded(presenterId, "presenterId");
        var scheduled = presenters.findById(new PresenterWeekId(presenterId, week)).orElseThrow(AccountProblem::notFound);
        if (!Boolean.FALSE.equals(scheduled.getStudent().getClassType())) throw AccountProblem.notFound();
        // Insert-only even on repeat/concurrent calls; never overwrite an approved leave.
        absences.insertUnexcusedIfMissing(presenterId, week);
        return Absence.from(absences.findById(new StudentWeekId(presenterId, week)).orElseThrow(AccountProblem::notFound));
    }

    @Transactional(readOnly = true)
    public Absences absences(int week) {
        WeekInput.requireValid(week);
        return new Absences(week, absences.findAllByWeekOrderByStudentIdAsc(week).stream().map(Absence::from).toList());
    }

    @Transactional
    public AttendancePass recordReviewerAttendance(int week) {
        WeekInput.requireValid(week);
        var mode = participation.forWeek(week).mode();
        if (mode == ClassMode.NO_CLASS) return new AttendancePass(week, mode, 0, List.of());

        // Lock in a stable order, shared with ballot submission and leave approval.
        var roster = reviewers.findAllForAttendance();
        var present = submissions.findAllByWeekOrderByReviewerIdAsc(week).stream()
                .map(row -> row.getReviewerId()).collect(Collectors.toSet());
        int created = 0;
        List<ReviewerAttendance> results = new ArrayList<>();
        for (var reviewer : roster) {
            String id = reviewer.getReviewerId();
            if (!present.contains(id)) created += absences.insertUnexcusedIfMissing(id, week);
            var qualification = recount(reviewer, week);
            var currentAbsence = absences.findById(new StudentWeekId(id, week)).map(Absence::from).orElse(null);
            results.add(new ReviewerAttendance(qualification, currentAbsence));
        }
        reviewers.flush();
        return new AttendancePass(week, mode, created, List.copyOf(results));
    }

    /** No grade writes here; the future leave orchestrator must wrap this and its grade changes atomically. */
    @Transactional
    public LeaveApproval approveLeave(String studentId, int week) {
        WeekInput.requireValid(week);
        AccountInputs.bounded(studentId, "studentId");
        // Always take a Reviewer lock before an Absence lock, matching attendance lock order.
        var reviewer = reviewers.findByIdForUpdate(studentId);
        var absence = absences.findForApproval(studentId, week).orElseThrow(AccountProblem::notFound);
        absence.setLeave(true);
        absences.saveAndFlush(absence);
        var qualification = reviewer.map(row -> recount(row, week)).orElse(null);
        reviewers.flush();
        return new LeaveApproval(Absence.from(absence), qualification);
    }

    private Qualification recount(ReviewerEntity reviewer, int week) {
        long count = absences.countByStudentIdAndLeaveFalseAndWeekLessThanEqual(reviewer.getReviewerId(), week);
        boolean qualified = count < 2;
        reviewer.setIsQualified(qualified);
        return new Qualification(reviewer.getReviewerId(), qualified, count);
    }
}

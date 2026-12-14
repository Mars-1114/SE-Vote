package com.isslab.se_form_backend.web.attendance;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.persistence.entity.AbsenceEntity;
import java.util.List;

public final class AttendanceResults {
    private AttendanceResults() { }

    public record Absence(String studentId, Integer week, Boolean leave) {
        public static Absence from(AbsenceEntity row) {
            return new Absence(row.getStudentId(), row.getWeek(), row.getLeave());
        }
    }
    public record Absences(int week, List<Absence> items) { }
    public record Qualification(String reviewerId, boolean isQualified, long unexcusedAbsencesThroughWeek) { }
    public record ReviewerAttendance(Qualification reviewer, Absence absence) { }
    public record AttendancePass(int week, ClassMode mode, int reviewerAbsencesCreated, List<ReviewerAttendance> reviewers) { }
    // Internal handoff only: T09 wraps this operation with existing-grade updates.
    public record LeaveApproval(Absence absence, Qualification reviewer) { }
}

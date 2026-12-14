package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.ballot.ClassMode;
import com.isslab.se_form_backend.persistence.entity.PresenterEntity;
import com.isslab.se_form_backend.persistence.repository.AbsenceRepository;
import com.isslab.se_form_backend.persistence.repository.PresenterRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/** Shared same-week participation definition for ballots and attendance. */
@Service
public class ClassParticipationService {
    private final PresenterRepository presenters;
    private final AbsenceRepository absences;

    public ClassParticipationService(PresenterRepository presenters, AbsenceRepository absences) {
        this.presenters = presenters;
        this.absences = absences;
    }

    public record Participation(ClassMode mode, List<PresenterEntity> presenters) { }

    @Transactional(readOnly = true)
    public Participation forWeek(int week) {
        // Do not cache Reviewer Absence entities before attendance acquires Reviewer locks:
        // a concurrent leave approval could otherwise leave stale values in that context.
        var absentIds = Set.copyOf(absences.findStudentIdsByWeek(week));
        var participating = presenters.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(week).stream()
                .filter(row -> !absentIds.contains(row.getPresenterId())).toList();
        return new Participation(ClassMode.forPresenterCount(participating.size()), participating);
    }
}

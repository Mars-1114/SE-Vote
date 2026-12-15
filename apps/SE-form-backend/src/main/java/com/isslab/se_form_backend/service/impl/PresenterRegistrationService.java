package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.persistence.entity.*;
import com.isslab.se_form_backend.persistence.repository.*;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PresenterRegistrationService {
    private final PresenterRepository presenters;
    private final StudentRepository students;
    private final AbsenceRepository absences;
    private final JdbcTemplate jdbc;
    public PresenterRegistrationService(PresenterRepository presenters, StudentRepository students, AbsenceRepository absences, JdbcTemplate jdbc) {
        this.presenters = presenters; this.students = students; this.absences = absences; this.jdbc = jdbc;
    }
    public record Registration(String presenterId, int presentOrder) { }
    public record Presenter(String presenterId, int week, int presentOrder, String presenterName, boolean participating, Boolean leave) { }
    public record Presenters(int week, List<Presenter> items) { }

    @Transactional(readOnly = true)
    public Presenters list(int week) {
        WeekInput.requireValid(week);
        return new Presenters(week, views(week));
    }

    @Transactional
    public Presenters register(int week, List<Registration> registrations) {
        WeekInput.requireValid(week);
        // Transaction-local mutex also protects an empty week. No table/state is added.
        jdbc.queryForList("select pg_advisory_xact_lock(1397053012, ?)", week);
        var existing = presenters.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(week).stream()
                .collect(Collectors.toMap(PresenterEntity::getPresenterId, Function.identity()));
        Set<String> ids = new HashSet<>();
        List<PresenterEntity> updates = new ArrayList<>();
        for (var request : registrations) {
            AccountInputs.bounded(request.presenterId(), "presenterId");
            if (request.presentOrder() <= 0 || !ids.add(request.presenterId())) throw AccountProblem.invalid("presenters", "positive order and unique IDs required");
            var student = students.findById(request.presenterId()).orElseThrow(AccountProblem::notFound);
            if (student.getClassType()) throw AccountProblem.invalid("presenterId", "must identify an in-service student");
            var row = existing.get(request.presenterId());
            if (row == null) row = PresenterEntity.builder().presenterId(request.presenterId()).week(week).build();
            row.setPresentOrder(request.presentOrder()); updates.add(row);
        }
        Set<String> resulting = new HashSet<>(existing.keySet()); resulting.addAll(ids);
        if (resulting.size() > 4) throw new AccountProblem(HttpStatus.CONFLICT, "PRESENTER_LIMIT_EXCEEDED", "Weekly presenter limit exceeded.");
        presenters.saveAllAndFlush(updates);
        return new Presenters(week, views(week));
    }

    private List<Presenter> views(int week) {
        var absent = absences.findAllByWeekOrderByStudentIdAsc(week).stream()
                .collect(Collectors.toMap(AbsenceEntity::getStudentId, Function.identity()));
        return presenters.findAllByWeekOrderByPresentOrderAscPresenterIdAsc(week).stream().map(row -> {
            var absence = absent.get(row.getPresenterId());
            String name = students.findById(row.getPresenterId()).orElseThrow(AccountProblem::notFound).getName();
            return new Presenter(row.getPresenterId(), week, row.getPresentOrder(), name, absence == null,
                    absence == null ? null : absence.getLeave());
        }).toList();
    }
}

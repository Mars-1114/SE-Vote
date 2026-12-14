package com.isslab.se_form_backend.controller;

import com.isslab.se_form_backend.service.impl.AttendanceService;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.AccountProblem;
import com.isslab.se_form_backend.web.attendance.AttendanceResults.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/weeks/{week}")
@PreAuthorize("hasRole('ADMIN')")
public class AttendanceController {
    private final AttendanceService attendance;

    public AttendanceController(AttendanceService attendance) {
        this.attendance = attendance;
    }

    @PutMapping("/presenters/{presenterId}/absence")
    public Absence recordPresenterAbsence(@PathVariable String week, @PathVariable String presenterId,
                                          @RequestBody(required = false) byte[] body) {
        if (body != null && body.length != 0) throw AccountProblem.invalid("body", "this operation accepts no body");
        return attendance.recordPresenterAbsence(presenterId, WeekInput.parse(week));
    }

    @GetMapping("/absences")
    public Absences list(@PathVariable String week) {
        return attendance.absences(WeekInput.parse(week));
    }
}

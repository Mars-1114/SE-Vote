package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.service.impl.*;
import com.isslab.se_form_backend.web.*;
import com.isslab.se_form_backend.web.account.*;
import com.isslab.se_form_backend.grading.WeeklyGradingResults;
import com.isslab.se_form_backend.web.attendance.AttendanceResults;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/weeks/{week}")
@PreAuthorize("hasRole('ADMIN')")
public class WeeklyAdminController {
    private final PresenterRegistrationService registration;
    private final WeeklyGradingService grading;
    private final GradeReadService reads;
    public WeeklyAdminController(PresenterRegistrationService registration, WeeklyGradingService grading, GradeReadService reads) {
        this.registration = registration; this.grading = grading; this.reads = reads;
    }
    @GetMapping("/presenters") public PresenterRegistrationService.Presenters presenters(@PathVariable String week) {
        return registration.list(WeekInput.parse(week));
    }
    @PutMapping("/presenters/{presenterId}") public PresenterRegistrationService.Presenter register(@PathVariable String week,
            @PathVariable String presenterId, @RequestBody JsonNode body) {
        AccountInputs.object(body, "presentOrder");
        var result = registration.register(WeekInput.parse(week), List.of(new PresenterRegistrationService.Registration(presenterId, positiveInt(body, "presentOrder"))));
        return result.items().stream().filter(row -> row.presenterId().equals(presenterId)).findFirst().orElseThrow();
    }
    @PostMapping("/presenters/batch") public PresenterRegistrationService.Presenters registerBatch(@PathVariable String week, @RequestBody JsonNode body) {
        AccountInputs.object(body, "presenters");
        if (!body.has("presenters") || !body.get("presenters").isArray()) throw AccountProblem.invalid("presenters", "must be an array");
        List<PresenterRegistrationService.Registration> items = new ArrayList<>();
        for (var row : body.get("presenters")) {
            AccountInputs.object(row, "presenterId", "presentOrder");
            items.add(new PresenterRegistrationService.Registration(AccountInputs.string(row, "presenterId"), positiveInt(row, "presentOrder")));
        }
        return registration.register(WeekInput.parse(week), items);
    }
    @PostMapping("/conclude") public WeeklyGradingResults.Conclusion conclude(@PathVariable String week, @RequestBody(required = false) byte[] body) {
        noBody(body); return grading.conclude(WeekInput.parse(week));
    }
    public record LeaveResponse(AttendanceResults.Absence absence, AttendanceResults.Qualification reviewer,
                                GradeViews.Reviewer reviewerGrade, GradeViews.Presenter presenterGrade) { }
    @PutMapping("/absences/{studentId}/leave") public LeaveResponse approveLeave(@PathVariable String week, @PathVariable String studentId, @RequestBody JsonNode body) {
        AccountInputs.object(body, "leave");
        if (!body.has("leave") || !body.get("leave").isBoolean() || !body.get("leave").booleanValue()) throw AccountProblem.invalid("leave", "only true is accepted");
        var result = grading.approveLeave(studentId, WeekInput.parse(week));
        return new LeaveResponse(result.absence(), result.reviewer(), GradeViews.reviewer(result.reviewerGrade()), GradeViews.presenter(result.presenterGrade()));
    }
    public record OverrideResponse(int week, GradeViews.Reviewer reviewerGrade, int presenterGradesRecalculated) { }
    @PutMapping("/reviewer-grades/{reviewerId}/override") public OverrideResponse override(@PathVariable String week, @PathVariable String reviewerId, @RequestBody JsonNode body) {
        AccountInputs.object(body, "grade");
        if (!body.has("grade") || !body.get("grade").isNumber() || body.get("grade").doubleValue() != 100.0) throw AccountProblem.invalid("grade", "only 100 is accepted");
        var result = grading.overrideReviewer(reviewerId, WeekInput.parse(week));
        return new OverrideResponse(result.week(), GradeViews.reviewer(result.reviewerGrade()), result.presenterGradesRecalculated());
    }
    @PostMapping("/presenter-grades/recalculate") public WeeklyGradingResults.Recalculation recalculate(@PathVariable String week, @RequestBody(required = false) byte[] body) {
        noBody(body); return grading.recalculatePresenters(WeekInput.parse(week));
    }
    @GetMapping("/reviewer-grades") public GradeReadService.ReviewerGrades reviewers(@PathVariable String week) { return reads.reviewers(WeekInput.parse(week)); }
    @GetMapping("/presenter-grades") public GradeReadService.PresenterGrades grades(@PathVariable String week) { return reads.presenters(WeekInput.parse(week)); }
    private static int positiveInt(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0) throw AccountProblem.invalid(field, "must be a positive JSON integer");
        return value.intValue();
    }
    private static void noBody(byte[] body) { if (body != null && body.length != 0) throw AccountProblem.invalid("body", "this operation accepts no body"); }
}

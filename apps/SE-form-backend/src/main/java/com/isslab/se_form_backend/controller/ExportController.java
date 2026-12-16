package com.isslab.se_form_backend.controller;

import com.isslab.se_form_backend.export.ExportKind;
import com.isslab.se_form_backend.export.ExportResult;
import com.isslab.se_form_backend.service.impl.ExportService;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/weeks/{week}/exports")
@PreAuthorize("hasRole('ADMIN')")
public class ExportController {
    private final ExportService exports;
    public ExportController(ExportService exports) { this.exports = exports; }

    @PostMapping("/{kind}")
    @ResponseStatus(HttpStatus.CREATED)
    public ExportResult create(@PathVariable String week, @PathVariable String kind,
                               @RequestBody(required = false) byte[] body) {
        if (body != null && body.length != 0) throw AccountProblem.invalid("body", "this operation accepts no body");
        return exports.create(WeekInput.parse(week), ExportKind.parse(kind));
    }
}

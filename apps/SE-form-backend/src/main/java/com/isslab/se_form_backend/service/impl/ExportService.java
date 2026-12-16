package com.isslab.se_form_backend.service.impl;

import com.isslab.se_form_backend.audit.WorkflowErrorReporter;
import com.isslab.se_form_backend.export.ExportKind;
import com.isslab.se_form_backend.export.ExportResult;
import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

@Service
public class ExportService {
    private final ExportDataService data;
    private final CsvWriter writer;
    private final WorkflowErrorReporter errors;
    private final Map<ExportKind, Path> roots;

    public ExportService(ExportDataService data, CsvWriter writer, WorkflowErrorReporter errors,
                         @Value("${csv.output-path.grades}") String grades,
                         @Value("${csv.output-path.forms}") String forms,
                         @Value("${csv.output-path.records}") String records) {
        this.data = data;
        this.writer = writer;
        this.errors = errors;
        roots = Map.of(ExportKind.REVIEWER_GRADES, Path.of(grades), ExportKind.PRESENTER_GRADES, Path.of(grades),
                ExportKind.SUBMISSIONS, Path.of(forms), ExportKind.ABSENCES, Path.of(forms), ExportKind.VOTES, Path.of(records));
    }

    public ExportResult create(int week, ExportKind kind) {
        WeekInput.requireValid(week);
        try {
            var rows = data.snapshot(week, kind);
            return writer.write(roots.get(kind), week, kind, rows);
        } catch (IOException | RuntimeException failure) {
            errors.reportExport(kind.value(), week, failure);
            var problem = new AccountProblem(HttpStatus.INTERNAL_SERVER_ERROR, "EXPORT_FAILED", "Export could not be completed.");
            problem.initCause(failure);
            throw problem;
        }
    }
}

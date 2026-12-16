package com.isslab.se_form_backend.export;

import com.isslab.se_form_backend.audit.WorkflowErrorReporter;
import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.service.impl.ExportDataService;
import com.isslab.se_form_backend.service.impl.ExportService;
import com.isslab.se_form_backend.web.account.AccountProblem;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExportServiceTest {
    private final ExportDataService data = mock(ExportDataService.class);
    private final CsvWriter writer = mock(CsvWriter.class);
    private final WorkflowErrorReporter reporter = mock(WorkflowErrorReporter.class);
    private final ExportService service = new ExportService(data, writer, reporter, "grades", "forms", "records");

    @Test void persistenceFailurePreventsFilesystemWorkAndMapsToExportFailed() {
        var cause = new org.springframework.dao.DataAccessResourceFailureException("private SQL");
        when(data.snapshot(14, ExportKind.REVIEWER_GRADES)).thenThrow(cause);
        assertThatThrownBy(() -> service.create(14, ExportKind.REVIEWER_GRADES)).isInstanceOfSatisfying(AccountProblem.class, problem -> {
            assertThat(problem.code()).isEqualTo("EXPORT_FAILED");
            assertThat(problem.status().value()).isEqualTo(500);
            assertThat(problem.getCause()).isSameAs(cause);
        });
        verifyNoInteractions(writer);
        verify(reporter).reportExport("reviewer-grades", 14, cause);
    }

    @Test void ioFailureMapsToExportFailedAndReportsOriginalSanitizableCause() throws Exception {
        var rows = List.<List<?>>of(List.of(14, "001", "p", "A"));
        when(data.snapshot(14, ExportKind.VOTES)).thenReturn(rows);
        var cause = new IOException("private path/password");
        when(writer.write(Path.of("records"), 14, ExportKind.VOTES, rows)).thenThrow(cause);
        assertThatThrownBy(() -> service.create(14, ExportKind.VOTES)).isInstanceOfSatisfying(AccountProblem.class,
                problem -> assertThat(problem.code()).isEqualTo("EXPORT_FAILED"));
        verify(reporter).reportExport("votes", 14, cause);
    }
}

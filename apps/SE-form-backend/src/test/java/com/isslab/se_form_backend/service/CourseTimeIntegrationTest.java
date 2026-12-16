package com.isslab.se_form_backend.service;

import com.isslab.se_form_backend.export.ExportKind;
import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.util.CourseTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.*;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class CourseTimeIntegrationTest {
    @Test void everyExportUsesTheInjectedUtcPlusEightClock(@TempDir Path directory) throws Exception {
        var time = new CourseTime(Clock.fixed(Instant.parse("2026-09-13T16:00:00Z"), ZoneOffset.UTC));
        var writer = new CsvWriter(time);
        for (var kind : ExportKind.values()) writer.write(directory, 2, kind, List.of());
        try (var files = Files.list(directory.resolve("2"))) {
            assertThat(files.map(path -> path.getFileName().toString()).toList())
                    .hasSize(5).allMatch(name -> name.contains("_20260914T000000+0800_") && name.endsWith(".csv"));
        }
    }
}

package com.isslab.se_form_backend.helper;

import com.isslab.se_form_backend.export.ExportKind;
import com.isslab.se_form_backend.export.ExportResult;
import com.isslab.se_form_backend.util.CourseTime;
import com.isslab.se_form_backend.web.WeekInput;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Write privately, close fully, then atomically publish. Never append or swallow errors. */
public class CsvWriter {
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssxx", Locale.ROOT);
    private static final DateTimeFormatter API_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX", Locale.ROOT);
    private final CourseTime time;

    public CsvWriter(CourseTime time) { this.time = time; }

    public ExportResult write(Path root, int week, ExportKind kind, List<? extends List<?>> rows) throws IOException {
        WeekInput.requireValid(week);
        var generatedAt = time.submissionDateTime();
        String fileName = kind.value() + "_" + generatedAt.format(FILE_TIME) + "_" + UUID.randomUUID() + ".csv";
        Path directory = root.resolve(Integer.toString(week));
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "." + kind.value() + "-", ".tmp");
        try {
            var format = CSVFormat.RFC4180.builder().setHeader(kind.header())
                    .setRecordSeparator("\r\n").setNullString("").build();
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8);
                 var csv = new CSVPrinter(writer, format)) {
                for (var row : rows) csv.printRecord(row);
            }
            // If atomic publication is unavailable, fail closed rather than publish a partial CSV.
            Files.move(temporary, directory.resolve(fileName), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException failure) {
            try { Files.deleteIfExists(temporary); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
        return new ExportResult(week, kind.value(), fileName, week + "/" + fileName,
                rows.size(), "UTF-8", generatedAt.format(API_TIME));
    }
}

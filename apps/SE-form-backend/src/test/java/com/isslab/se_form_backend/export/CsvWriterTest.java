package com.isslab.se_form_backend.export;

import com.isslab.se_form_backend.helper.CsvWriter;
import com.isslab.se_form_backend.util.CourseTime;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class CsvWriterTest {
    @TempDir Path root;
    private final CsvWriter writer = new CsvWriter(new CourseTime(
            Clock.fixed(Instant.parse("2026-12-31T16:00:00Z"), ZoneOffset.ofHours(-7))));

    @Test void writesUtf8CrLfEscapedTextAndUnquotedNullChoicesWithoutBom() throws Exception {
        String comment = "中文,\"引號\"\r\n下一行\n保留";
        var result = writer.write(root, 14, ExportKind.SUBMISSIONS,
                List.of(Arrays.asList(14, "00123", null, null, comment, "2027-01-01T00:00:00+08:00")));
        Path file = root.resolve(result.relativePath());
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(raw).isEqualTo("week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime\r\n"
                + "14,00123,,,\"中文,\"\"引號\"\"\r\n下一行\n保留\",2027-01-01T00:00:00+08:00\r\n");
        assertThat(Files.readAllBytes(file)[0]).isEqualTo((byte) 'w');
        try (var parser = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).build().parse(Files.newBufferedReader(file, StandardCharsets.UTF_8))) {
            var record = parser.getRecords().getFirst();
            assertThat(record.get("reviewerId")).isEqualTo("00123");
            assertThat(record.get("comment")).isEqualTo(comment);
            assertThat(record.get("bestPresenterId")).isEmpty();
        }
        assertThat(result.generatedAt()).isEqualTo("2027-01-01T00:00:00+08:00");
        assertThat(result.fileName()).matches("submissions_20270101T000000\\+0800_[0-9a-f-]{36}\\.csv");
        assertThat(result.relativePath()).isEqualTo("14/" + result.fileName());
        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.encoding()).isEqualTo("UTF-8");
    }

    @Test void emptyExportsHaveOneHeaderAndSameSecondExportsNeverAppend() throws Exception {
        for (var kind : ExportKind.values()) {
            var first = writer.write(root, 1, kind, List.of());
            var second = writer.write(root, 1, kind, List.of());
            assertThat(first.fileName()).isNotEqualTo(second.fileName());
            assertThat(first.rowCount()).isZero();
            assertThat(Files.readString(root.resolve(first.relativePath()))).isEqualTo(String.join(",", kind.header()) + "\r\n");
            assertThat(Files.readString(root.resolve(second.relativePath()))).isEqualTo(String.join(",", kind.header()) + "\r\n");
        }
        try (var paths = Files.list(root.resolve("1"))) { assertThat(paths.toList()).hasSize(10).allMatch(path -> path.toString().endsWith(".csv")); }
    }

    @Test void ioFailureIsPropagatedAndNeverReturnsSuccessMetadata() throws Exception {
        Path blocked = Files.writeString(root.resolve("blocked"), "not a directory");
        assertThatThrownBy(() -> writer.write(blocked, 14, ExportKind.VOTES, List.of())).isInstanceOf(java.io.IOException.class);
        assertThat(Files.readString(blocked)).isEqualTo("not a directory");
    }

    @Test void midWriteFailureRemovesTemporaryFileInsteadOfPublishingPartialCsv() {
        Object broken = new Object() { @Override public String toString() { throw new IllegalStateException("private comment"); } };
        assertThatThrownBy(() -> writer.write(root, 14, ExportKind.VOTES,
                List.of(List.of(14, "r", "p", "A"), List.of(14, "r", "q", broken))))
                .isInstanceOf(IllegalStateException.class);
        try (var paths = Files.list(root.resolve("14"))) { assertThat(paths.toList()).isEmpty(); }
        catch (java.io.IOException error) { throw new AssertionError(error); }
    }
}

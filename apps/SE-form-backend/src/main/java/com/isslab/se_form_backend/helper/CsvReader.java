package com.isslab.se_form_backend.helper;

import com.isslab.se_form_backend.web.account.*;
import org.apache.commons.csv.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.*;
import java.util.*;

/** Parse and validate the entire roster before any database writes. */
public class CsvReader {
    public record RosterRow(long row, StudentProfile student) { }
    private static final List<String> HEADER = List.of("studentId", "name", "classType", "email");

    public List<RosterRow> loadStudentsFromCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) throw csv(1, "file", "missing CSV header");
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var reader = new PushbackReader(new BufferedReader(new InputStreamReader(file.getInputStream(), decoder)), 1)) {
            int first = reader.read();
            if (first != -1 && first != '\uFEFF') reader.unread(first);
            try (var parser = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).build().parse(reader)) {
                List<CSVRecord> records = parser.getRecords();
                if (records.isEmpty()) throw csv(1, "file", "missing CSV header");
                CSVRecord header = records.getFirst();
                if (header.size() != HEADER.size()) throw csv(1, "header", "expected studentId,name,classType,email");
                for (int i = 0; i < HEADER.size(); i++) {
                    if (!HEADER.get(i).equals(header.get(i))) throw csv(1, "header", "expected studentId,name,classType,email");
                }
                List<RosterRow> result = new ArrayList<>();
                Set<String> ids = new HashSet<>();
                for (CSVRecord record : records.subList(1, records.size())) {
                    long row = record.getRecordNumber();
                    if (record.size() != HEADER.size()) throw csv(row, "row", "expected four fields");
                    if (!record.get(2).equals("true") && !record.get(2).equals("false")) {
                        throw csv(row, "classType", "expected true or false");
                    }
                    StudentProfile profile = new StudentProfile(record.get(0), record.get(1), Boolean.valueOf(record.get(2)), record.get(3));
                    try { AccountInputs.validate(profile); }
                    catch (AccountProblem ex) {
                        List<Map<String, Object>> details = ex.details().stream().map(detail -> {
                            Map<String, Object> copy = new LinkedHashMap<>(detail); copy.put("row", row); return copy;
                        }).toList();
                        throw new AccountProblem(HttpStatus.BAD_REQUEST, "INVALID_CSV", "Invalid roster record.", details);
                    }
                    if (!ids.add(profile.studentId())) {
                        throw new AccountProblem(HttpStatus.CONFLICT, "DUPLICATE_STUDENT", "Duplicate roster student.",
                                List.of(Map.of("row", row, "field", "studentId", "reason", "duplicate ID in file")));
                    }
                    result.add(new RosterRow(row, profile));
                }
                return List.copyOf(result);
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException ex) {
            throw new AccountProblem(HttpStatus.BAD_REQUEST, "INVALID_CSV", "Cannot parse UTF-8 roster CSV.");
        }
    }

    private static AccountProblem csv(long row, String field, String reason) {
        return new AccountProblem(HttpStatus.BAD_REQUEST, "INVALID_CSV", "Invalid roster CSV.",
                List.of(Map.of("row", row, "field", field, "reason", reason)));
    }
}

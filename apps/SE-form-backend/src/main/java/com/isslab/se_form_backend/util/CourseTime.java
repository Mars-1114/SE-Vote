package com.isslab.se_form_backend.util;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/** All course calendar and human-readable timestamps use fixed UTC+08:00. */
public final class CourseTime {
    public static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);
    private static final DateTimeFormatter SUBMISSION = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX");
    private static final DateTimeFormatter EXPORT = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssxx");
    private final Clock clock;

    public CourseTime(Clock clock) {
        this.clock = clock.withZone(OFFSET);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public int currentWeek(LocalDate semesterStart) {
        long days = ChronoUnit.DAYS.between(semesterStart, today());
        return days < 0 ? 1 : Math.toIntExact(days / 7 + 1);
    }

    public String submissionTimestamp() {
        return submissionDateTime().format(SUBMISSION);
    }

    public OffsetDateTime submissionDateTime() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    public String exportTimestamp() {
        return OffsetDateTime.now(clock).format(EXPORT);
    }
}

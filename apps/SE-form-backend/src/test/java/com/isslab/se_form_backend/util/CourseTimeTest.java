package com.isslab.se_form_backend.util;

import com.isslab.se_form_backend.config.CourseTimeConfig;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

class CourseTimeTest {
    private CourseTime at(String instant) {
        return new CourseTime(Clock.fixed(Instant.parse(instant), ZoneId.of("America/Los_Angeles")));
    }

    @Test
    void changesDateAtUtcPlusEightMidnight() {
        assertThat(at("2026-09-13T15:59:59Z").today()).isEqualTo(LocalDate.of(2026, 9, 13));
        assertThat(at("2026-09-13T16:00:00Z").today()).isEqualTo(LocalDate.of(2026, 9, 14));
    }

    @Test
    void changesSemesterWeekAtLocalMondayNotAtUtcMonday() {
        LocalDate start = LocalDate.of(2026, 9, 7);
        assertThat(at("2026-09-06T15:59:59Z").currentWeek(start)).isEqualTo(1);
        assertThat(at("2026-09-06T16:00:00Z").currentWeek(start)).isEqualTo(1);
        assertThat(at("2026-09-13T15:59:59Z").currentWeek(start)).isEqualTo(1);
        assertThat(at("2026-09-13T16:00:00Z").currentWeek(start)).isEqualTo(2);
    }

    @Test
    void timestampsHaveTheFixedOffsetAndSecondsPrecision() {
        CourseTime time = at("2026-12-31T16:00:00.987Z");
        assertThat(time.submissionTimestamp()).isEqualTo("2027-01-01T00:00:00+08:00");
        assertThat(time.exportTimestamp()).isEqualTo("20270101T000000+0800");
    }

    @Test
    void doesNotDependOnHostDefaultTimeZone() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));
            assertThat(at("2026-09-13T16:00:00Z").submissionTimestamp()).isEqualTo("2026-09-14T00:00:00+08:00");
            assertThat(new CourseTimeConfig().courseClock().getZone()).isEqualTo(CourseTime.OFFSET);
        } finally {
            TimeZone.setDefault(original);
        }
    }
}

package com.isslab.se_form_backend.controller;

import com.isslab.se_form_backend.util.CourseTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InformationControllerTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(CourseTime.class, () -> new CourseTime(Clock.fixed(Instant.parse("2026-09-13T16:00:00Z"), ZoneOffset.ofHours(-7))))
            .withUserConfiguration(InformationController.class)
            .withPropertyValues("app.frontEnd.taEmail=ta@example.edu");

    @ParameterizedTest @ValueSource(ints = {2025, 2031})
    void semesterEndpointUsesConfiguredStartYearAsANumber(int year) {
        runner.withPropertyValues("date.semesterStartDay=" + year + "-09-07")
                .run(context -> MockMvcBuilders.standaloneSetup(context.getBean(InformationController.class)).build()
                        .perform(get("/api/info/semester")).andExpect(status().isOk())
                        .andExpect(content().json("{\"year\":" + year + "}")).andExpect(jsonPath("$.year").isNumber()));
    }

    @Test void publicWeekUsesInjectedUtc8ClockAndCanonicalIntegerWithoutLegacyPresenterService() {
        runner.withPropertyValues("date.semesterStartDay=2026-09-07").run(context -> {
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(InformationController.class)).build();
            mvc.perform(get("/api/info/week/current")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.week").value(2)).andExpect(jsonPath("$.week").isNumber());
            mvc.perform(get("/api/info/email/ta")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value("ta@example.edu"));
        });
    }
}

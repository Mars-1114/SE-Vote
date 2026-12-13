package com.isslab.se_form_backend.controller;

import com.isslab.se_form_backend.service.impl.PresenterService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InformationControllerTest {
    @ParameterizedTest
    @ValueSource(ints = {2025, 2031})
    void semesterEndpointUsesConfiguredStartYearAsANumber(int year) {
        new ApplicationContextRunner()
                .withBean(PresenterService.class, () -> mock(PresenterService.class))
                .withUserConfiguration(InformationController.class)
                .withPropertyValues("date.semesterStartDay=" + year + "-09-07",
                        "app.frontEnd.taEmail=ta@example.edu")
                .run(context -> MockMvcBuilders.standaloneSetup(context.getBean(InformationController.class)).build()
                        .perform(get("/api/info/semester"))
                        .andExpect(status().isOk())
                        .andExpect(content().json("{\"year\":" + year + "}"))
                        .andExpect(jsonPath("$.year").isNumber()));
    }
}

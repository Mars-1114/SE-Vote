package com.isslab.se_form_backend.controller;

import com.isslab.se_form_backend.util.CourseTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/info")
public class InformationController {
    private final CourseTime time;
    private final LocalDate semesterStart;
    private final String taEmail;

    public InformationController(CourseTime time, @Value("${date.semesterStartDay}") String semesterStartDay,
                                 @Value("${app.frontEnd.taEmail}") String taEmail) {
        this.time = time;
        this.semesterStart = LocalDate.parse(semesterStartDay);
        this.taEmail = taEmail;
    }

    public record Email(String email) { }
    @GetMapping("/email/ta") public Email getTAEmail() { return new Email(taEmail); }

    @GetMapping("/week/current") public Map<String, Integer> getCurrentWeek() {
        return Map.of("week", time.currentWeek(semesterStart));
    }

    @GetMapping("/semester") public Map<String, Integer> getSemester() {
        return Map.of("year", semesterStart.getYear());
    }
}

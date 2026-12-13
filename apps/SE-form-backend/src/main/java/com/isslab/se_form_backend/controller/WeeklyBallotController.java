package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.service.impl.WeeklyBallotService;
import com.isslab.se_form_backend.web.account.AccountProblem;
import com.isslab.se_form_backend.web.ballot.BallotRequest;
import com.isslab.se_form_backend.web.ballot.BallotResponses.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/weeks/{week}")
public class WeeklyBallotController {
    private final WeeklyBallotService ballots;

    public WeeklyBallotController(WeeklyBallotService ballots) {
        this.ballots = ballots;
    }

    @GetMapping("/context")
    @PreAuthorize("hasRole('USER') and !hasRole('ADMIN')")
    public Context context(@PathVariable String week, Authentication authentication) {
        return ballots.context(authentication.getName(), parseWeek(week));
    }

    @PutMapping("/submission")
    @PreAuthorize("hasRole('USER') and !hasRole('ADMIN')")
    public Submission submit(@PathVariable String week, @RequestBody JsonNode body, Authentication authentication) {
        return ballots.submit(authentication.getName(), parseWeek(week), BallotRequest.parse(body));
    }

    @GetMapping("/submissions")
    @PreAuthorize("hasRole('ADMIN')")
    public Submissions submissions(@PathVariable String week) {
        return ballots.submissions(parseWeek(week));
    }

    private int parseWeek(String text) {
        if (!text.matches("[0-9]+")) throw AccountProblem.invalid("week", "must use positive decimal integer syntax");
        try {
            int week = Integer.parseInt(text);
            if (week > 0) return week;
        } catch (NumberFormatException ignored) { }
        throw AccountProblem.invalid("week", "must be a positive 32-bit integer");
    }
}

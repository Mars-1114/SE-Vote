package com.isslab.se_form_backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.isslab.se_form_backend.service.impl.WeeklyBallotService;
import com.isslab.se_form_backend.web.WeekInput;
import com.isslab.se_form_backend.web.ballot.BallotRequest;
import com.isslab.se_form_backend.web.ballot.BallotResponses.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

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
        return ballots.context(authentication.getName(), WeekInput.parse(week));
    }

    @PutMapping("/submission")
    @PreAuthorize("hasRole('USER') and !hasRole('ADMIN')")
    public Submission submit(@PathVariable String week, @RequestBody JsonNode body, Authentication authentication) {
        return ballots.submit(authentication.getName(), (UUID) authentication.getCredentials(),
                WeekInput.parse(week), BallotRequest.parse(body));
    }

    @GetMapping("/submissions")
    @PreAuthorize("hasRole('ADMIN')")
    public Submissions submissions(@PathVariable String week) {
        return ballots.submissions(WeekInput.parse(week));
    }
}

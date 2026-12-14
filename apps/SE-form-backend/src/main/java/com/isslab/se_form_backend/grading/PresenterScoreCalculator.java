package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.config.GradingProperties;

import java.util.*;

/** Voting-only weighted averages and a common weekly adjustment from original ballots. */
public final class PresenterScoreCalculator {
    private final Map<String, Double> scores;
    private final double target;

    public PresenterScoreCalculator(GradingProperties properties) {
        Objects.requireNonNull(properties, "Validated grading properties are required");
        this.scores = properties.scores();
        this.target = properties.presenterTarget();
    }

    // No automatic/override flag: the final weekly grade is the sole inclusion criterion.
    public record FinalBallot(String reviewerId, VotingChoices choices, Double grade) { }
    public record Result(String presenterId, double rawGrade, double grade) { }
    // Raw scores/adjustment are a calculation handoff, not additional persisted/API fields.
    public record WeeklyResult(int contributingReviewers, double adjustment, List<Result> presenters) { }

    public WeeklyResult calculate(List<String> participatingPresenters, List<FinalBallot> finalBallots) {
        validatePresenters(participatingPresenters);
        if (finalBallots == null || finalBallots.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Final reviewer ballots must be non-null");
        }
        var presenters = List.copyOf(participatingPresenters);
        var ballots = List.copyOf(finalBallots);
        int[][] totals = new int[presenters.size()][3];
        Set<String> reviewers = new HashSet<>();
        int contributors = 0;
        for (var ballot : ballots) {
            if (ballot.reviewerId() == null || ballot.reviewerId().isBlank() || !reviewers.add(ballot.reviewerId())) {
                throw new IllegalArgumentException("Each reviewer must have one identified final ballot");
            }
            Double grade = ballot.grade();
            if (grade != null && (!Double.isFinite(grade) || grade < 0 || grade > 100)) {
                throw new IllegalArgumentException("Final reviewer grades must be null or finite values from zero to 100");
            }
            if (grade == null || grade != 100.0) continue;

            var choices = ballot.choices();
            if (choices == null || choices.bestPresenterId() == null || choices.worstPresenterId() == null
                    || !presenters.contains(choices.bestPresenterId()) || !presenters.contains(choices.worstPresenterId())
                    || choices.bestPresenterId().equals(choices.worstPresenterId())) {
                throw new IllegalArgumentException("A contributing grade-100 reviewer must have a valid voting ballot");
            }
            var ratings = choices.ratings(presenters);
            for (int i = 0; i < presenters.size(); i++) {
                int category = switch (ratings.get(presenters.get(i))) {
                    case A -> 0;
                    case B -> 1;
                    case C -> 2;
                };
                totals[i][category]++;
            }
            contributors++;
        }
        if (contributors == 0) {
            throw new IllegalArgumentException("Presenter voting grades require at least one contributing ballot");
        }

        double[] raw = new double[presenters.size()];
        double max = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < raw.length; i++) {
            // Algebraically identical to sum(P_x * score_x), with one division to
            // avoid introducing probability-rounding drift before the target comparison.
            raw[i] = (totals[i][0] * scores.get("A") + totals[i][1] * scores.get("B")
                    + totals[i][2] * scores.get("C")) / contributors;
            max = Math.max(max, raw[i]);
        }
        double adjustment = Math.max(0, target - max);
        List<Result> results = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            results.add(new Result(presenters.get(i), raw[i], raw[i] + adjustment));
        }
        return new WeeklyResult(contributors, adjustment, List.copyOf(results));
    }

    private static void validatePresenters(List<String> presenters) {
        if (presenters == null || presenters.size() < 2 || presenters.size() > 4
                || presenters.stream().anyMatch(id -> id == null || id.isBlank())
                || new HashSet<>(presenters).size() != presenters.size()) {
            throw new IllegalArgumentException("Voting requires two to four distinct participating presenter IDs");
        }
    }
}

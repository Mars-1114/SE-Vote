package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.config.GradingProperties;

import java.util.*;

/** One-pass leave-one-reviewer-out support, over an already eligible voting cohort. */
public final class ReviewerSupportCalculator {
    private static final double LOG_THREE = Math.log(3);
    private final double t;

    public ReviewerSupportCalculator(double t) {
        if (!Double.isFinite(t) || t < 0 || t > 1) {
            throw new IllegalArgumentException("Support parameter t must be finite and between zero and one");
        }
        this.t = t;
    }

    public record Ballot(String reviewerId, VotingChoices choices) { }
    public record Result(String reviewerId, double supportA, double supportC, double grade) { }

    /** No absence handling, peer removal by grade, rounding, persistence or shared calculation state. */
    public List<Result> calculate(List<String> participatingPresenters, List<Ballot> eligibleBallots) {
        validate(participatingPresenters, eligibleBallots);
        var presenters = List.copyOf(participatingPresenters);
        var ballots = List.copyOf(eligibleBallots);
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < presenters.size(); i++) index.put(presenters.get(i), i);

        // Category order A, B, C matches the Python reference's summation order.
        int[][] totals = new int[presenters.size()][3];
        for (var ballot : ballots) {
            var ratings = ballot.choices().ratings(presenters);
            for (int i = 0; i < presenters.size(); i++) {
                int category = switch (ratings.get(presenters.get(i))) {
                    case A -> 0;
                    case B -> 1;
                    case C -> 2;
                };
                totals[i][category]++;
            }
        }
        List<Result> results = new ArrayList<>(ballots.size());
        for (var ballot : ballots) {
            double supportA = peerSupport(totals[index.get(ballot.choices().bestPresenterId())], 0, ballots.size() - 1);
            double supportC = peerSupport(totals[index.get(ballot.choices().worstPresenterId())], 2, ballots.size() - 1);
            results.add(new Result(ballot.reviewerId(), supportA, supportC, gradeForSupports(supportA, supportC)));
        }
        results.sort(Comparator.comparing(Result::reviewerId));
        return List.copyOf(results);
    }

    private double peerSupport(int[] totals, int ownCategory, int peerTotal) {
        double[] p = new double[3];
        double entropy = 0;
        for (int category = 0; category < p.length; category++) {
            p[category] = (totals[category] - (category == ownCategory ? 1 : 0)) / (double) peerTotal;
            if (p[category] > 0) entropy -= p[category] * Math.log(p[category]);
        }
        double h = entropy / LOG_THREE;
        double ac = p[0] + p[2];
        double beta = ac > 0 ? (ownCategory == 0 ? p[2] : p[0]) / ac : 0.5;
        double support = 0;
        for (int category = 0; category < p.length; category++) {
            int x = 1 - category;
            double base;
            double direction;
            if (ownCategory == 0) {
                base = Math.max(0, 1 + (1 - h * h) * (x - 1) * (1 - t));
                direction = Math.max(0, 1 + (1 - h) * (x - 1) * beta);
            } else {
                base = Math.max(0, 1 + (1 - h * h) * (-x - 1) * (1 - t));
                direction = Math.max(0, 1 - (1 - h) * (x + 1) * beta);
            }
            support += p[category] * (base * direction);
        }
        return support;
    }

    // Keep the comparison on the original doubles; L is a local intermediate, not a result field.
    static double gradeForSupports(double supportA, double supportC) {
        if (!Double.isFinite(supportA) || !Double.isFinite(supportC)
                || supportA < 0 || supportA > 1 || supportC < 0 || supportC > 1) {
            throw new IllegalArgumentException("Support scores must be finite and between zero and one");
        }
        double l = (supportA + supportC) / 2;
        return l <= GradingProperties.REVIEWER_THRESHOLD ? 60.0 : 100.0;
    }

    private static void validate(List<String> presenters, List<Ballot> ballots) {
        if (presenters == null || presenters.size() < 2 || presenters.size() > 4
                || presenters.stream().anyMatch(id -> id == null || id.isBlank())
                || new HashSet<>(presenters).size() != presenters.size()) {
            throw new IllegalArgumentException("Voting requires two to four distinct nonblank presenter IDs");
        }
        // Production assumes >50 eligible reviewers; two is the mathematical leave-one-out minimum.
        if (ballots == null || ballots.size() < 2) {
            throw new IllegalArgumentException("Leave-one-out support requires at least two reviewers");
        }
        Set<String> reviewerIds = new HashSet<>();
        for (var ballot : ballots) {
            if (ballot == null || ballot.reviewerId() == null || ballot.reviewerId().isBlank()
                    || !reviewerIds.add(ballot.reviewerId()) || ballot.choices() == null) {
                throw new IllegalArgumentException("Each reviewer must have one identified compact ballot");
            }
            var choices = ballot.choices();
            if (choices.bestPresenterId() == null || choices.worstPresenterId() == null
                    || !presenters.contains(choices.bestPresenterId()) || !presenters.contains(choices.worstPresenterId())
                    || choices.bestPresenterId().equals(choices.worstPresenterId())) {
                throw new IllegalArgumentException("Ballot choices must be distinct participating presenter IDs");
            }
        }
    }
}

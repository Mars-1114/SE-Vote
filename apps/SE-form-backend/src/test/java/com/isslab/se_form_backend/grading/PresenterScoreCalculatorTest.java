package com.isslab.se_form_backend.grading;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.config.GradingProperties;
import com.isslab.se_form_backend.grading.PresenterScoreCalculator.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.*;

class PresenterScoreCalculatorTest {
    private static final double EPSILON = 1e-12;
    private final PresenterScoreCalculator calculator = new PresenterScoreCalculator(new GradingProperties(0.25, 90, null));
    private final List<String> three = List.of("P1", "P2", "P3");

    private static FinalBallot ballot(String id, String best, String worst, Double grade) {
        return new FinalBallot(id, new VotingChoices(best, worst), grade);
    }

    // 3/5 A and 2/5 C for P1, 2/5 A and 2/5 C for P2, 4/5 B and 1/5 C for P3.
    private static List<FinalBallot> example(int repeats) {
        List<FinalBallot> ballots = new ArrayList<>();
        for (int i = 0; i < repeats; i++) {
            ballots.add(ballot("R" + i + "a", "P1", "P2", 100.0));
            ballots.add(ballot("R" + i + "b", "P1", "P2", 100.0));
            ballots.add(ballot("R" + i + "c", "P2", "P1", 100.0));
            ballots.add(ballot("R" + i + "d", "P2", "P1", 100.0));
            ballots.add(ballot("R" + i + "e", "P1", "P3", 100.0));
        }
        return ballots;
    }

    private static List<Double> raw(WeeklyResult result) { return result.presenters().stream().map(Result::rawGrade).toList(); }
    private static List<Double> grades(WeeklyResult result) { return result.presenters().stream().map(Result::grade).toList(); }

    @Test
    void default88_85_82ShiftsTo90_87_84WithMoreThan50Contributors() {
        var result = calculator.calculate(three, example(12));
        assertThat(result.contributingReviewers()).isEqualTo(60);
        assertThat(raw(result)).containsExactly(88.0, 85.0, 82.0);
        assertThat(result.adjustment()).isEqualTo(2);
        assertThat(grades(result)).containsExactly(90.0, 87.0, 84.0);
        assertThat(result.presenters().stream().mapToDouble(Result::rawGrade).average().orElseThrow()).isEqualTo(85);
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 4})
    void completeBalancedBallotsPreserveDefaultMeanAndTiesForEveryPresenterCount(int count) {
        var presenters = new ArrayList<>(List.of("P1", "P2", "P3", "P4").subList(0, count));
        var ballots = new ArrayList<FinalBallot>();
        for (int i = 0; i < count * 20; i++) {
            ballots.add(ballot("R" + i, presenters.get(i % count), presenters.get((i + 1) % count), 100.0));
        }
        var result = calculator.calculate(presenters, ballots);
        assertThat(result.presenters()).allSatisfy(row -> {
            assertThat(row.rawGrade()).isCloseTo(85, offset(EPSILON));
            assertThat(row.grade()).isCloseTo(90, offset(EPSILON));
        });
        assertThat(result.adjustment()).isCloseTo(5, offset(EPSILON));
    }

    @Test
    void maxExactlyAtTargetDoesNotShift() {
        var result = calculator.calculate(three, List.of(ballot("R1", "P1", "P2", 100.0),
                ballot("R2", "P2", "P1", 100.0), ballot("R3", "P1", "P3", 100.0)));
        assertThat(raw(result)).containsExactly(90.0, 85.0, 80.0);
        assertThat(result.adjustment()).isZero();
        assertThat(grades(result)).isEqualTo(raw(result));
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 4})
    void maxAboveTargetDoesNotShiftAndOnlyParticipatingPresentersAreReturned(int count) {
        var presenters = List.of("P1", "P2", "P3", "P4").subList(0, count);
        var result = calculator.calculate(presenters, List.of(ballot("R", "P1", "P2", 100.0)));
        assertThat(result.presenters()).hasSize(count);
        assertThat(result.presenters().stream().map(Result::presenterId).toList()).containsExactlyElementsOf(presenters);
        assertThat(result.presenters().get(0).grade()).isEqualTo(100);
        assertThat(result.presenters().get(1).grade()).isEqualTo(70);
        assertThat(result.presenters().stream().mapToDouble(Result::rawGrade).average().orElseThrow()).isEqualTo(85);
        assertThat(result.adjustment()).isZero();
    }

    @Test
    void customMappingAndTargetDriveWeightedAveragesAndCommonShift() {
        var instance = new PresenterScoreCalculator(new GradingProperties(0.25, 85, Map.of("A", 95.0, "B", 80.0, "C", 65.0)));
        var result = instance.calculate(three, example(12));
        assertThat(raw(result)).containsExactly(83.0, 80.0, 77.0);
        assertThat(result.adjustment()).isEqualTo(2);
        assertThat(grades(result)).containsExactly(85.0, 82.0, 79.0);
    }

    @Test
    void asymmetricCustomMappingDoesNotAssumeBIsMidpoint() {
        var instance = new PresenterScoreCalculator(new GradingProperties(0.25, 95, Map.of("A", 100.0, "B", 90.0, "C", 70.0)));
        var result = instance.calculate(three, List.of(ballot("R", "P1", "P2", 100.0)));
        assertThat(raw(result)).containsExactly(100.0, 70.0, 90.0);
        assertThat(result.adjustment()).isZero();
    }

    @Test
    void fractionalMappingRetainsRawAndAdjustedPrecision() {
        var instance = new PresenterScoreCalculator(new GradingProperties(0.25, 90,
                Map.of("A", 99.5, "B", 84.75, "C", 70.25)));
        var result = instance.calculate(three, example(1));
        assertThat(raw(result).get(0)).isCloseTo(87.8, offset(EPSILON));
        assertThat(raw(result).get(1)).isCloseTo(84.85, offset(EPSILON));
        assertThat(raw(result).get(2)).isCloseTo(81.85, offset(EPSILON));
        assertThat(grades(result).get(0)).isCloseTo(90, offset(EPSILON));
        assertThat(grades(result).get(1)).isCloseTo(87.05, offset(EPSILON));
        assertThat(grades(result).get(2)).isCloseTo(84.05, offset(EPSILON));
    }

    @Test
    void neighboringTargetValuesUseUnroundedComparisonWithoutTolerance() {
        var justAbove = new PresenterScoreCalculator(new GradingProperties(0.25, Math.nextUp(88.0), null));
        var justBelow = new PresenterScoreCalculator(new GradingProperties(0.25, Math.nextDown(88.0), null));
        assertThat(justAbove.calculate(three, example(1)).adjustment()).isEqualTo(Math.nextUp(88.0) - 88.0);
        assertThat(justBelow.calculate(three, example(1)).adjustment()).isZero();
    }

    @Test
    void rawAndAdjustedScoresRetainPrecisionWithoutDisplayRounding() {
        var ballots = new ArrayList<FinalBallot>();
        for (int i = 0; i < 6; i++) ballots.add(ballot("R" + i, "P1", "P2", 100.0));
        ballots.add(ballot("R6", "P2", "P1", 100.0));
        var result = calculator.calculate(List.of("P1", "P2"), ballots);
        assertThat(result.presenters().getFirst().rawGrade()).isCloseTo(670.0 / 7, offset(EPSILON));
        assertThat(result.presenters().getLast().grade()).isCloseTo(520.0 / 7, offset(EPSILON));
        assertThat(result.presenters().getFirst().grade()).isNotEqualTo(95.7);
        var instance = new PresenterScoreCalculator(new GradingProperties(0.25, 88.000000001, null));
        var barelyShifted = instance.calculate(three, example(1));
        assertThat(barelyShifted.adjustment()).isPositive();
        assertThat(barelyShifted.presenters().getFirst().grade()).isEqualTo(88.000000001);
    }

    @Test
    void nullZero60_75AndNearly100GradesAreExcludedBeforeReadingTheirChoices() {
        var baseline = example(12);
        var ballots = new ArrayList<>(baseline);
        int i = 0;
        for (Double grade : Arrays.asList(null, 0.0, 60.0, 75.0, Math.nextDown(100.0))) {
            ballots.add(new FinalBallot("excluded" + i++, null, grade));
        }
        assertThat(calculator.calculate(three, ballots)).isEqualTo(calculator.calculate(three, baseline));
    }

    @Test
    void taOverride100IsIncludedWithoutRescoringReviewerSupportsOrUsingPriorAdjustedGrades() {
        var beforeBallots = new ArrayList<>(example(1));
        beforeBallots.add(ballot("override", "P3", "P1", 60.0));
        var before = calculator.calculate(three, beforeBallots);
        assertThat(grades(before)).containsExactly(90.0, 87.0, 84.0);
        assertThat(before.adjustment()).isEqualTo(2);
        var afterBallots = new ArrayList<>(example(1));
        afterBallots.add(ballot("override", "P3", "P1", 100.0));
        var after = calculator.calculate(three, afterBallots);
        assertThat(after.contributingReviewers()).isEqualTo(6);
        assertThat(raw(after)).allSatisfy(score -> assertThat(score).isCloseTo(85, offset(EPSILON)));
        assertThat(grades(after)).allSatisfy(score -> assertThat(score).isCloseTo(90, offset(EPSILON)));
        assertThat(after.adjustment()).isCloseTo(5, offset(EPSILON));
        var fresh = new PresenterScoreCalculator(new GradingProperties(0.25, 90, null));
        assertThat(after).isEqualTo(fresh.calculate(three, afterBallots));
        assertThat(grades(before)).containsExactly(90.0, 87.0, 84.0);
    }

    @Test
    void commonShiftPreservesAllPairwiseGapsAndInputOrderDoesNotChangeScores() {
        var result = calculator.calculate(three, example(12));
        for (var a : result.presenters()) {
            for (var b : result.presenters()) {
                assertThat(a.grade() - b.grade()).isCloseTo(a.rawGrade() - b.rawGrade(), offset(EPSILON));
            }
        }
        var reversedBallots = new ArrayList<>(example(12));
        Collections.reverse(reversedBallots);
        var reordered = calculator.calculate(List.of("P3", "P2", "P1"), reversedBallots);
        assertThat(reordered.presenters().stream().map(Result::presenterId).toList()).containsExactly("P3", "P2", "P1");
        assertThat(reordered.presenters().stream().collect(Collectors.toMap(Result::presenterId, Result::grade)))
                .isEqualTo(result.presenters().stream().collect(Collectors.toMap(Result::presenterId, Result::grade)));
    }

    @Test
    void rareGrade100BallotSurvivesEvenWhenLegacyZScoreWouldRemoveIt() {
        var ballots = new ArrayList<FinalBallot>();
        for (int i = 0; i < 60; i++) ballots.add(ballot("R" + i, "P1", "P2", 100.0));
        ballots.add(ballot("TA-approved", "P2", "P1", 100.0));
        var result = calculator.calculate(List.of("P1", "P2"), ballots);
        double mean = (60 * 100.0 + 70) / 61;
        double populationStd = 30 * Math.sqrt(60) / 61;
        assertThat(Math.abs((70 - mean) / populationStd)).isGreaterThan(2.5);
        assertThat(result.contributingReviewers()).isEqualTo(61);
        assertThat(result.presenters().getFirst().grade()).isCloseTo(mean, offset(EPSILON)).isNotEqualTo(100);
        assertThat(result.presenters().getLast().grade()).isCloseTo((60 * 70.0 + 100) / 61, offset(EPSILON)).isNotEqualTo(70);
        assertThat(result.adjustment()).isZero();
    }

    @Test
    void noClassRollCallAndEmptyContributingCohortsCannotProduceFallbackGrades() {
        for (var presenters : List.of(List.<String>of(), List.of("P1"), List.of("P1", "P1"), List.of("P1", " "),
                List.of("P1", "P2", "P3", "P4", "P5"), Arrays.asList("P1", null))) {
            assertThatThrownBy(() -> calculator.calculate(presenters, example(1))).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> calculator.calculate(null, example(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(three, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(three, List.of(new FinalBallot("absent", null, 75.0))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(three, List.of(new FinalBallot("roll-call", new VotingChoices(null, null), 100.0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void absentOrCrossWeekPresentersCannotBeChoicesInAContributingVotingBallot() {
        for (var choices : List.of(new VotingChoices("absent", "P2"), new VotingChoices("P1", "other-week"),
                new VotingChoices("P1", "P1"), new VotingChoices(null, "P2"), new VotingChoices("P1", null))) {
            assertThatThrownBy(() -> calculator.calculate(three, List.of(new FinalBallot("R", choices, 100.0))))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> calculator.calculate(three, List.of(new FinalBallot("R", null, 100.0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest @ValueSource(doubles = {-1, 100.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void invalidFinalReviewerGradesAreRejected(double grade) {
        assertThatThrownBy(() -> calculator.calculate(three, List.of(ballot("R", "P1", "P2", grade))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void duplicateOrUnidentifiedReviewerRowsCannotBeCountedTwice() {
        var valid = ballot("R", "P1", "P2", 100.0);
        for (var invalid : Arrays.asList(null, valid, ballot("R", "P1", "P2", 60.0),
                ballot("", "P1", "P2", 100.0), ballot(null, "P1", "P2", 100.0))) {
            assertThatThrownBy(() -> calculator.calculate(three, Arrays.asList(valid, invalid))).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> calculator.calculate(three, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resultsAreImmutableAndSharedCalculatorCanProcessIndependentCohortsConcurrently() throws Exception {
        var ballots = example(12);
        var expected = List.copyOf(ballots);
        var result = calculator.calculate(three, ballots);
        assertThatThrownBy(() -> result.presenters().clear()).isInstanceOf(UnsupportedOperationException.class);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> calculator.calculate(three, ballots));
            var b = executor.submit(() -> calculator.calculate(List.of("P1", "P2"), List.of(ballot("other-week", "P2", "P1", 100.0))));
            assertThat(a.get(10, TimeUnit.SECONDS)).isEqualTo(result);
            assertThat(grades(b.get(10, TimeUnit.SECONDS))).containsExactly(70.0, 100.0);
        }
        assertThat(ballots).isEqualTo(expected);
        assertThat(calculator.calculate(three, ballots)).isEqualTo(result);
    }
}

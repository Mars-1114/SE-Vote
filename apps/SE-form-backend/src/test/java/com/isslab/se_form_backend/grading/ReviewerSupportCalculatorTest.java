package com.isslab.se_form_backend.grading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.config.GradingProperties;
import com.isslab.se_form_backend.grading.ReviewerSupportCalculator.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.*;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;

class ReviewerSupportCalculatorTest {
    private static final double TOLERANCE = 1e-12;
    private final ReviewerSupportCalculator calculator = new ReviewerSupportCalculator(0.25);

    record Oracle(String name, double t, List<String> presenters, List<Ballot> ballots, List<Result> expected) {
        @Override public String toString() { return name; }
    }

    static List<Oracle> oracles() throws IOException {
        try (var source = ReviewerSupportCalculatorTest.class.getResourceAsStream("/grading/reviewer-support-reference.json")) {
            if (source == null) throw new IllegalStateException("Missing full-precision Python oracle");
            var root = new ObjectMapper().readTree(source);
            assertThat(root.get("referenceFile").asText()).isEqualTo("revised_support.py");
            assertThat(root.get("referenceSha256").asText()).isEqualTo("5aa060ad4dc5c681c986435068765125f142eba9bec4972c6c668d36baa3c7a1");
            assertThat(root.get("absoluteTolerance").asDouble()).isEqualTo(TOLERANCE);
            List<Oracle> cases = new ArrayList<>();
            for (JsonNode row : root.get("cases")) {
                List<String> presenters = new ArrayList<>();
                row.get("presenters").forEach(p -> presenters.add(p.asText()));
                List<Ballot> ballots = new ArrayList<>();
                row.get("ballots").forEach(b -> ballots.add(ballot(b.get("reviewerId").asText(),
                        b.get("bestPresenterId").asText(), b.get("worstPresenterId").asText())));
                List<Result> expected = new ArrayList<>();
                row.get("expected").forEach(r -> expected.add(new Result(r.get("reviewerId").asText(),
                        r.get("supportA").asDouble(), r.get("supportC").asDouble(), r.get("grade").asDouble())));
                cases.add(new Oracle(row.get("name").asText(), row.get("t").asDouble(), presenters, ballots, expected));
            }
            return cases;
        }
    }

    static Stream<Oracle> referenceCases() throws IOException { return oracles().stream(); }

    @ParameterizedTest(name = "Python parity: {0}")
    @MethodSource("referenceCases")
    void matchesFullPrecisionPythonReference(Oracle oracle) {
        assertThat(oracle.presenters()).hasSizeBetween(2, 4);
        assertThat(oracle.ballots().size()).isGreaterThan(50);
        var actual = new ReviewerSupportCalculator(oracle.t()).calculate(oracle.presenters(), oracle.ballots());
        assertThat(actual).hasSameSizeAs(oracle.expected());
        double maxError = 0;
        for (int i = 0; i < actual.size(); i++) {
            var result = actual.get(i);
            var expected = oracle.expected().get(i);
            assertThat(result.reviewerId()).isEqualTo(expected.reviewerId());
            assertThat(result.supportA()).as("%s support A", result.reviewerId()).isCloseTo(expected.supportA(), offset(TOLERANCE));
            assertThat(result.supportC()).as("%s support C", result.reviewerId()).isCloseTo(expected.supportC(), offset(TOLERANCE));
            assertThat(result.grade()).as("%s grade", result.reviewerId()).isEqualTo(expected.grade());
            maxError = Math.max(maxError, Math.max(Math.abs(result.supportA() - expected.supportA()),
                    Math.abs(result.supportC() - expected.supportC())));
        }
        System.out.printf(Locale.ROOT, "Python parity %s: %d reviewers, max absolute support error %.17g%n",
                oracle.name(), actual.size(), maxError);
    }

    static Ballot ballot(String reviewer, String best, String worst) {
        return new Ballot(reviewer, new VotingChoices(best, worst));
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 4})
    void unanimousPeersGiveFullSupportWithImplicitBPresenters(int count) {
        List<String> presenters = new ArrayList<>(List.of("P1", "P2", "P3", "P4").subList(0, count));
        var results = calculator.calculate(presenters, List.of(ballot("R1", "P1", "P2"), ballot("R2", "P1", "P2")));
        assertThat(results).allMatch(r -> r.supportA() == 1 && r.supportC() == 1 && r.grade() == 100);
    }

    @ParameterizedTest @ValueSource(doubles = {0, 0.25, 1})
    void ownVoteIsExcludedFromBothDistributionAndWeightsAndOppositionIsClamped(double t) {
        var results = new ReviewerSupportCalculator(t).calculate(List.of("P1", "P2"),
                List.of(ballot("R1", "P1", "P2"), ballot("R2", "P2", "P1")));
        assertThat(results).allMatch(r -> r.supportA() == 0 && r.supportC() == 0 && r.grade() == 60);
    }

    @ParameterizedTest @ValueSource(doubles = {0, 0.25, 1})
    void allBPeersUseHalfDirectionalFallbackAndConfiguredT(double t) {
        var results = new ReviewerSupportCalculator(t).calculate(List.of("P1", "P2", "P3"), List.of(
                ballot("R0", "P3", "P2"), ballot("R1", "P1", "P2"), ballot("R2", "P1", "P2")));
        var examined = results.getFirst();
        assertThat(examined.supportA()).isEqualTo(t * 0.5);
        assertThat(examined.supportC()).isEqualTo(1);
    }

    @Test
    void maximumEntropyUsesNaturalLogNormalization() {
        var results = calculator.calculate(List.of("P1", "P2", "P3"), List.of(
                ballot("R0", "P1", "P2"), ballot("R1", "P1", "P2"),
                ballot("R2", "P2", "P3"), ballot("R3", "P3", "P1")));
        assertThat(results.getFirst().supportA()).isCloseTo(1, offset(1e-15));
        assertThat(results.getFirst().supportC()).isCloseTo(1, offset(1e-15));
    }

    @Test
    void gradesBelowAndExactlyAtThresholdAre60AndAboveIs100WithoutRounding() {
        double threshold = GradingProperties.REVIEWER_THRESHOLD;
        assertThat(ReviewerSupportCalculator.gradeForSupports(Math.nextDown(threshold), Math.nextDown(threshold))).isEqualTo(60);
        assertThat(ReviewerSupportCalculator.gradeForSupports(threshold, threshold)).isEqualTo(60);
        assertThat(ReviewerSupportCalculator.gradeForSupports(Math.nextUp(threshold), Math.nextUp(threshold))).isEqualTo(100);
        assertThat(ReviewerSupportCalculator.gradeForSupports(threshold + 1e-9, threshold + 1e-9)).isEqualTo(100);
    }

    @Test
    void outliersRemainPeersForTheSinglePassInsteadOfBeingRemovedAndRescored() {
        var ballots = new ArrayList<Ballot>();
        for (int i = 0; i < 60; i++) ballots.add(ballot("R%03d".formatted(i), "P1", "P2"));
        ballots.add(ballot("outlier", "P2", "P1"));
        var onePass = calculator.calculate(List.of("P1", "P2"), ballots);
        assertThat(onePass).hasSize(61);
        assertThat(onePass.getLast().grade()).isEqualTo(60);
        assertThat(onePass.getFirst().supportA()).isLessThan(1);
        assertThat(onePass.getFirst().supportC()).isLessThan(1);
        var filtered = calculator.calculate(List.of("P1", "P2"), ballots.subList(0, 60));
        assertThat(filtered.getFirst().supportA()).isEqualTo(1);
        assertThat(filtered.getFirst().supportC()).isEqualTo(1);
    }

    @Test
    void swappingAAndCIsSymmetricAndInputOrderCannotChangeResults() throws IOException {
        for (var oracle : oracles()) {
            var instance = new ReviewerSupportCalculator(oracle.t());
            var original = instance.calculate(oracle.presenters(), oracle.ballots());
            var flipped = oracle.ballots().stream().map(b -> ballot(b.reviewerId(), b.choices().worstPresenterId(), b.choices().bestPresenterId())).toList();
            var swapped = instance.calculate(oracle.presenters(), flipped);
            for (int i = 0; i < original.size(); i++) {
                assertThat(swapped.get(i).supportA()).isCloseTo(original.get(i).supportC(), offset(TOLERANCE));
                assertThat(swapped.get(i).supportC()).isCloseTo(original.get(i).supportA(), offset(TOLERANCE));
                assertThat(swapped.get(i).grade()).isEqualTo(original.get(i).grade());
            }
            var reversedBallots = new ArrayList<>(oracle.ballots());
            var reversedPresenters = new ArrayList<>(oracle.presenters());
            Collections.reverse(reversedBallots);
            Collections.reverse(reversedPresenters);
            assertThat(instance.calculate(reversedPresenters, reversedBallots)).isEqualTo(original);
        }
    }

    @Test
    void callsAreIndependentAndResultsDoNotMutateInput() {
        var presenters = new ArrayList<>(List.of("P1", "P2"));
        var first = new ArrayList<>(List.of(ballot("R1", "P1", "P2"), ballot("R2", "P1", "P2")));
        var expected = List.copyOf(first);
        var results = calculator.calculate(presenters, first);
        calculator.calculate(presenters, List.of(ballot("R3", "P1", "P2"), ballot("R4", "P2", "P1")));
        assertThat(calculator.calculate(presenters, first)).isEqualTo(results);
        assertThat(first).isEqualTo(expected);
        assertThat(presenters).containsExactly("P1", "P2");
        assertThatThrownBy(() -> results.clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest @ValueSource(doubles = {-0.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsInvalidT(double t) {
        assertThatThrownBy(() -> new ReviewerSupportCalculator(t)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest @ValueSource(doubles = {-0.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY})
    void invalidSupportsNeverBecomeFallbackGrades(double support) {
        assertThatThrownBy(() -> ReviewerSupportCalculator.gradeForSupports(support, 0.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewerSupportCalculator.gradeForSupports(0.5, support)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidCohortsNeverProducePartialOrFallbackResults() {
        var valid = ballot("R1", "P1", "P2");
        for (var invalid : Arrays.asList(null, ballot("R1", "P1", "P2"), ballot(" ", "P1", "P2"),
                new Ballot(null, new VotingChoices("P1", "P2")), new Ballot("R2", null),
                ballot("R2", null, "P2"), ballot("R2", "P1", null), ballot("R2", "P1", "P1"), ballot("R2", "P1", "absent"))) {
            assertThatThrownBy(() -> calculator.calculate(List.of("P1", "P2"), Arrays.asList(valid, invalid)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> calculator.calculate(List.of("P1", "P2"), null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(List.of("P1", "P2"), List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(List.of("P1", "P2"), List.of(valid))).isInstanceOf(IllegalArgumentException.class);
        var ballots = List.of(valid, ballot("R2", "P1", "P2"));
        for (var presenters : List.of(List.<String>of(), List.of("P1"), List.of("P1", "P1"),
                List.of("P1", " "), List.of("P1", "P2", "P3", "P4", "P5"), Arrays.asList("P1", null))) {
            assertThatThrownBy(() -> calculator.calculate(presenters, ballots)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> calculator.calculate(null, ballots)).isInstanceOf(IllegalArgumentException.class);
    }
}

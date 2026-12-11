package com.isslab.se_form_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Map;
import java.util.Set;

/** Settings shared by the grading calculators. Threshold policy is deliberately fixed. */
@ConfigurationProperties(prefix = "grading")
public record GradingProperties(
        @DefaultValue("0.25") double t,
        @DefaultValue("90.0") double presenterTarget,
        Map<String, Double> scores) {

    public static final double REVIEWER_THRESHOLD = 0.3815;

    public GradingProperties {
        if (!Double.isFinite(t) || t < 0 || t > 1) {
            throw new IllegalArgumentException("grading.t must be finite and between 0 and 1");
        }
        scores = scores == null ? Map.of("A", 100.0, "B", 85.0, "C", 70.0) : Map.copyOf(scores);
        if (!scores.keySet().equals(Set.of("A", "B", "C"))
                || scores.values().stream().anyMatch(value -> !Double.isFinite(value))) {
            throw new IllegalArgumentException("grading.scores must contain exactly finite A, B and C values");
        }
        double a = scores.get("A"), b = scores.get("B"), c = scores.get("C");
        if (!(100 >= a && a > b && b > c && c >= 0)) {
            throw new IllegalArgumentException("grading.scores must satisfy 100 >= A > B > C >= 0");
        }
        if (!Double.isFinite(presenterTarget) || !(a > presenterTarget && presenterTarget > b)) {
            throw new IllegalArgumentException("grading.presenter-target must satisfy A > target > B");
        }
    }
}

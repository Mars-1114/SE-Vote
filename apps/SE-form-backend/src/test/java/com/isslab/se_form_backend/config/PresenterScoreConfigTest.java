package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.grading.PresenterScoreCalculator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class PresenterScoreConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(PresenterScoreConfig.class);

    @Test
    void defaultSettingsWorkWithoutPrivateConfigurationOrDatabase() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var calculator = context.getBean(PresenterScoreCalculator.class);
            var result = calculator.calculate(List.of("P1", "P2"), List.of(
                    new PresenterScoreCalculator.FinalBallot("R1", new VotingChoices("P1", "P2"), 100.0),
                    new PresenterScoreCalculator.FinalBallot("R2", new VotingChoices("P2", "P1"), 100.0)));
            assertThat(result.adjustment()).isEqualTo(5);
            assertThat(result.presenters()).allMatch(row -> row.grade() == 90);
        });
    }

    @Test
    void configuredMapAndTargetAreUsedByTheBean() {
        runner.withPropertyValues("grading.scores[A]=95", "grading.scores[B]=80", "grading.scores[C]=65", "grading.presenter-target=85")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var calculator = context.getBean(PresenterScoreCalculator.class);
                    var result = calculator.calculate(List.of("P1", "P2"), List.of(
                            new PresenterScoreCalculator.FinalBallot("R1", new VotingChoices("P1", "P2"), 100.0),
                            new PresenterScoreCalculator.FinalBallot("R2", new VotingChoices("P2", "P1"), 100.0)));
                    assertThat(result.adjustment()).isEqualTo(5);
                    assertThat(result.presenters()).allMatch(row -> row.rawGrade() == 80 && row.grade() == 85);
                });
    }
}

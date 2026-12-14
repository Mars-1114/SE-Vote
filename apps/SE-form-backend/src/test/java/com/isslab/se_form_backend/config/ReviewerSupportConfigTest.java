package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.ballot.VotingChoices;
import com.isslab.se_form_backend.grading.ReviewerSupportCalculator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class ReviewerSupportConfigTest {
    @ParameterizedTest @ValueSource(doubles = {0, 0.25, 1})
    void calculatorUsesBoundTWithoutLoadingPrivateConfigurationOrDatabase(double t) {
        new ApplicationContextRunner().withUserConfiguration(ReviewerSupportConfig.class)
                .withPropertyValues("grading.t=" + t).run(context -> {
                    assertThat(context).hasNotFailed();
                    var calculator = context.getBean(ReviewerSupportCalculator.class);
                    var result = calculator.calculate(List.of("P1", "P2", "P3"), List.of(
                            new ReviewerSupportCalculator.Ballot("R0", new VotingChoices("P3", "P2")),
                            new ReviewerSupportCalculator.Ballot("R1", new VotingChoices("P1", "P2"))));
                    assertThat(result.getFirst().supportA()).isEqualTo(t * 0.5);
                });
    }
}

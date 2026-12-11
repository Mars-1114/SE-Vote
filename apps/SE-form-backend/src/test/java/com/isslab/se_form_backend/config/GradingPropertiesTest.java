package com.isslab.se_form_backend.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GradingPropertiesTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CourseTimeConfig.class);

    @Test
    void defaultsAreUsableWithoutAConfigurationFile() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            GradingProperties settings = context.getBean(GradingProperties.class);
            assertThat(settings.t()).isEqualTo(0.25);
            assertThat(settings.presenterTarget()).isEqualTo(90);
            assertThat(settings.scores()).containsExactlyInAnyOrderEntriesOf(Map.of("A", 100.0, "B", 85.0, "C", 70.0));
            assertThat(GradingProperties.REVIEWER_THRESHOLD).isEqualTo(0.3815);
            assertThatThrownBy(() -> settings.scores().put("A", 99.0)).isInstanceOf(UnsupportedOperationException.class);
        });
    }

    @Test
    void bindsACustomMappingAndBoundaryT() {
        runner.withPropertyValues("grading.t=1", "grading.presenter-target=85",
                "grading.scores[A]=95", "grading.scores[B]=80", "grading.scores[C]=70")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(GradingProperties.class).scores().get("A")).isEqualTo(95);
                    assertThat(context.getBean(GradingProperties.class).t()).isEqualTo(1);
                });
        runner.withPropertyValues("grading.t=0").run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"grading.t=-0.01", "grading.t=1.01", "grading.t=NaN",
            "grading.t=Infinity", "grading.presenter-target=NaN", "grading.presenter-target=Infinity",
            "grading.presenter-target=100", "grading.presenter-target=85"})
    void rejectsInvalidTOrTarget(String property) {
        runner.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"101,85,70", "100,100,70", "100,70,85", "100,85,-1", "NaN,85,70"})
    void rejectsInvalidMapping(String values) {
        String[] scores = values.split(",");
        runner.withPropertyValues("grading.scores[A]=" + scores[0], "grading.scores[B]=" + scores[1],
                "grading.scores[C]=" + scores[2]).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void rejectsIncompleteOrExtraCategories() {
        runner.withPropertyValues("grading.scores[A]=100").run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("grading.scores[A]=100", "grading.scores[B]=85",
                "grading.scores[C]=70", "grading.scores[D]=50").run(context -> assertThat(context).hasFailed());
    }

    @Test
    void exampleYamlLoadsAndProvidesAllCurrentlyRequiredSettings() throws IOException {
        var source = new YamlPropertySourceLoader().load("example", new ClassPathResource("application-example.yaml")).getFirst();
        runner.withInitializer(context -> context.getEnvironment().getPropertySources().addLast(source))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var env = context.getEnvironment();
                    assertThat(env.getRequiredProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://localhost:5433/isslab");
                    assertThat(env.getRequiredProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
                    assertThat(env.getRequiredProperty("spring.datasource.password")).isEqualTo("<database-password>");
                    assertThat(env.getRequiredProperty("admin.password")).isEqualTo("<admin-password>");
                    assertThat(env.getRequiredProperty("jwt.secretKey")).isEqualTo("<your-private-random-key-at-least-32-bytes>");
                    assertThat(env.getRequiredProperty("date.semesterStartDay")).isEqualTo("2026-09-07");
                    assertThat(env.getRequiredProperty("app.frontEnd.taEmail")).isNotBlank();
                    assertThat(env.getRequiredProperty("csv.output-path.records")).isNotBlank();
                    assertThat(context.getBean(GradingProperties.class).presenterTarget()).isEqualTo(90);
                });
    }
}

package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.grading.PresenterScoreCalculator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GradingProperties.class)
public class PresenterScoreConfig {
    @Bean
    public PresenterScoreCalculator presenterScoreCalculator(GradingProperties properties) {
        return new PresenterScoreCalculator(properties);
    }
}

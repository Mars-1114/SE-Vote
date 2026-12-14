package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.grading.ReviewerSupportCalculator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GradingProperties.class)
public class ReviewerSupportConfig {
    @Bean
    public ReviewerSupportCalculator reviewerSupportCalculator(GradingProperties properties) {
        return new ReviewerSupportCalculator(properties.t());
    }
}

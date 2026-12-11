package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.util.CourseTime;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GradingProperties.class)
public class CourseTimeConfig {
    @Bean
    public Clock courseClock() {
        return Clock.system(CourseTime.OFFSET);
    }

    @Bean
    public CourseTime courseTime(Clock courseClock) {
        return new CourseTime(courseClock);
    }
}

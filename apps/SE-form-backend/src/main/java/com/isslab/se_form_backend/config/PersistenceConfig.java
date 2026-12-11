package com.isslab.se_form_backend.config;

import com.isslab.se_form_backend.persistence.entity.StudentEntity;
import com.isslab.se_form_backend.persistence.repository.StudentRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = StudentEntity.class)
@EnableJpaRepositories(basePackageClasses = StudentRepository.class)
public class PersistenceConfig {
}


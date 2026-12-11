package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.ReviewerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReviewerRepository extends JpaRepository<ReviewerEntity, String> {
    List<ReviewerEntity> findAllByIsQualifiedTrue();
}

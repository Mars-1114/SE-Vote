package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.FormSubmissionEntity;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FormSubmissionRepository extends JpaRepository<FormSubmissionEntity, ReviewerWeekId> {
    List<FormSubmissionEntity> findAllByWeekOrderByReviewerIdAsc(Integer week);
    boolean existsByReviewerIdAndWeek(String reviewerId, Integer week);
}

package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.ReviewerGradeEntity;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReviewerGradeRepository extends JpaRepository<ReviewerGradeEntity, ReviewerWeekId> {
    List<ReviewerGradeEntity> findAllByWeekOrderByReviewerIdAsc(Integer week);
    List<ReviewerGradeEntity> findAllByWeekAndGrade(Integer week, Double grade);
}

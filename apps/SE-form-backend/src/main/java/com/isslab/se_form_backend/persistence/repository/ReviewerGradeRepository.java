package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.ReviewerGradeEntity;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface ReviewerGradeRepository extends JpaRepository<ReviewerGradeEntity, ReviewerWeekId> {
    List<ReviewerGradeEntity> findAllByWeekOrderByReviewerIdAsc(Integer week);
    List<ReviewerGradeEntity> findAllByWeekAndGrade(Integer week, Double grade);

    @Query("select max(g.week) from ReviewerGradeEntity g")
    Optional<Integer> latestGradedWeek();
}

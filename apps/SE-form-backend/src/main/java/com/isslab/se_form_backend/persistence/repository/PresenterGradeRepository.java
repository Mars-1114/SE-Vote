package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.PresenterGradeEntity;
import com.isslab.se_form_backend.persistence.entity.id.PresenterWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PresenterGradeRepository extends JpaRepository<PresenterGradeEntity, PresenterWeekId> {
    List<PresenterGradeEntity> findAllByWeek(Integer week);
}

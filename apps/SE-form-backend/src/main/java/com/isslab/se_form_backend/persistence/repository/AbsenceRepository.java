package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.AbsenceEntity;
import com.isslab.se_form_backend.persistence.entity.id.StudentWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AbsenceRepository extends JpaRepository<AbsenceEntity, StudentWeekId> {
    List<AbsenceEntity> findAllByWeekOrderByStudentIdAsc(Integer week);
    long countByStudentIdAndLeaveFalseAndWeekLessThanEqual(String studentId, Integer week);
}

package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.AbsenceEntity;
import com.isslab.se_form_backend.persistence.entity.id.StudentWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AbsenceRepository extends JpaRepository<AbsenceEntity, StudentWeekId> {
    List<AbsenceEntity> findAllByWeekOrderByStudentIdAsc(Integer week);
    long countByStudentIdAndLeaveFalseAndWeekLessThanEqual(String studentId, Integer week);

    @Query("select a.studentId from AbsenceEntity a where a.week = :week")
    List<String> findStudentIdsByWeek(@Param("week") int week);

    @Modifying(flushAutomatically = true)
    @Query(value = "insert into absence(student_id, week, leave) values (:id, :week, false) "
            + "on conflict (student_id, week) do nothing", nativeQuery = true)
    int insertUnexcusedIfMissing(@Param("id") String studentId, @Param("week") int week);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AbsenceEntity a where a.studentId = :id and a.week = :week")
    Optional<AbsenceEntity> findForApproval(@Param("id") String studentId, @Param("week") int week);
}

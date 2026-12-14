package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.ReviewerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewerRepository extends JpaRepository<ReviewerEntity, String> {
    List<ReviewerEntity> findAllByIsQualifiedTrue();

    // Shared by submissions and attendance/leave changes to serialize qualification checks.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReviewerEntity r where r.reviewerId = :id")
    Optional<ReviewerEntity> findByIdForUpdate(@Param("id") String reviewerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReviewerEntity r order by r.reviewerId")
    List<ReviewerEntity> findAllForAttendance();
}

package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.PresenterEntity;
import com.isslab.se_form_backend.persistence.entity.id.PresenterWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PresenterRepository extends JpaRepository<PresenterEntity, PresenterWeekId> {
    List<PresenterEntity> findAllByWeekOrderByPresentOrderAscPresenterIdAsc(Integer week);
    long countByWeek(Integer week);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PresenterEntity p where p.week = :week order by p.presentOrder, p.presenterId")
    List<PresenterEntity> findForGrading(@Param("week") int week);
}

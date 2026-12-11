package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.PresenterEntity;
import com.isslab.se_form_backend.persistence.entity.id.PresenterWeekId;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PresenterRepository extends JpaRepository<PresenterEntity, PresenterWeekId> {
    List<PresenterEntity> findAllByWeekOrderByPresentOrderAscPresenterIdAsc(Integer week);
    long countByWeek(Integer week);
}

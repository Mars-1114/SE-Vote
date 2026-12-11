package com.isslab.se_form_backend.repository;

import com.isslab.se_form_backend.entity.PresenterGradeEntity;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Compile-time adapter only; no obsolete table is queried or written. */
@Deprecated
@Repository("legacyPresenterRepository")
public class PresenterRepository {
    public void deleteByPresenterIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<Double> getGradesByPresenterIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public PresenterGradeEntity getByPresenterIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public PresenterGradeEntity getByWeekAndPresentOrder(String week, int order) { throw new LegacyPersistenceUnavailableException(); }
    public List<PresenterGradeEntity> findAllByWeek(String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<PresenterGradeEntity> findAllByPresenterIdInAndWeekIn(List<String> ids, List<String> weeks) { throw new LegacyPersistenceUnavailableException(); }
    public Set<String> getPresenterIdsByWeek(String week) { throw new LegacyPersistenceUnavailableException(); }
    public PresenterGradeEntity save(PresenterGradeEntity entity) { throw new LegacyPersistenceUnavailableException(); }
    public List<PresenterGradeEntity> saveAll(Iterable<PresenterGradeEntity> entities) { throw new LegacyPersistenceUnavailableException(); }
}

package com.isslab.se_form_backend.repository;

import com.isslab.se_form_backend.entity.ReviewerGradeEntity;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Compile-time adapter only; no obsolete table is queried or written. */
@Deprecated
@Repository("legacyReviewerRepository")
public class ReviewerRepository {
    public void deleteByReviewerIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<Double> getGradesByReviewerIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<ReviewerGradeEntity> findAllByWeekAndGradeIsNull(String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<ReviewerGradeEntity> findAllByWeek(String week) { throw new LegacyPersistenceUnavailableException(); }
    public ReviewerGradeEntity findByIdsAndGrade(String reviewerId, String presenterId, String week) { throw new LegacyPersistenceUnavailableException(); }
    public List<ReviewerGradeEntity> findAllById(Iterable<com.isslab.se_form_backend.entity.id.ReviewerGradeEntityId> ids) { throw new LegacyPersistenceUnavailableException(); }
    public ReviewerGradeEntity save(ReviewerGradeEntity entity) { throw new LegacyPersistenceUnavailableException(); }
    public List<ReviewerGradeEntity> saveAll(Iterable<ReviewerGradeEntity> entities) { throw new LegacyPersistenceUnavailableException(); }
}

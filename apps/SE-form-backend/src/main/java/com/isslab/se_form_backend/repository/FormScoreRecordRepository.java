package com.isslab.se_form_backend.repository;

import com.isslab.se_form_backend.entity.FormScoreRecordEntity;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Compile-time adapter only; no obsolete table is queried or written. */
@Deprecated
@Repository("legacyFormScoreRecordRepository")
public class FormScoreRecordRepository {
    public List<FormScoreRecordEntity> findAll() { throw new LegacyPersistenceUnavailableException(); }
    public Optional<FormScoreRecordEntity> findById(Long id) { throw new LegacyPersistenceUnavailableException(); }
    public FormScoreRecordEntity findByFormIdAndPresenterId(Long formId, String presenterId) { throw new LegacyPersistenceUnavailableException(); }
    public List<FormScoreRecordEntity> findByFormIdIn(List<Long> formIds) { throw new LegacyPersistenceUnavailableException(); }
    public List<FormScoreRecordEntity> findByFormIdAndReviewerIdInAndPresenterIdIn(Long formId, List<String> reviewers, List<String> presenters) { throw new LegacyPersistenceUnavailableException(); }
    public FormScoreRecordEntity save(FormScoreRecordEntity entity) { throw new LegacyPersistenceUnavailableException(); }
    public List<FormScoreRecordEntity> saveAll(Iterable<FormScoreRecordEntity> entities) { throw new LegacyPersistenceUnavailableException(); }
    public void deleteById(Long id) { throw new LegacyPersistenceUnavailableException(); }
}

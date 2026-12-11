package com.isslab.se_form_backend.repository;

import com.isslab.se_form_backend.entity.FormSubmissionEntity;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Compile-time adapter only; no obsolete table is queried or written. */
@Deprecated
@Repository("legacyFormSubmissionRepository")
public class FormSubmissionRepository {
    public List<FormSubmissionEntity> getAllByWeek(String week) { throw new LegacyPersistenceUnavailableException(); }
    public Long getIdBySubmitterIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public Optional<FormSubmissionEntity> findBySubmitterIdAndWeek(String id, String week) { throw new LegacyPersistenceUnavailableException(); }
    public FormSubmissionEntity save(FormSubmissionEntity entity) { throw new LegacyPersistenceUnavailableException(); }
}

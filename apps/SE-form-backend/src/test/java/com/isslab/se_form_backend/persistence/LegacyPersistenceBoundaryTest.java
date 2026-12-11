package com.isslab.se_form_backend.persistence;

import com.isslab.se_form_backend.repository.*;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class LegacyPersistenceBoundaryTest {
    @Test
    void legacyRepositoryEntryPointsCannotReadOrWriteRemovedTables() {
        assertThatThrownBy(() -> new StudentRepository().getStudentByStudentId("R1")).isInstanceOf(LegacyPersistenceUnavailableException.class);
        assertThatThrownBy(() -> new PresenterRepository().findAllByWeek("1")).isInstanceOf(LegacyPersistenceUnavailableException.class);
        assertThatThrownBy(() -> new ReviewerRepository().findAllByWeek("1")).isInstanceOf(LegacyPersistenceUnavailableException.class);
        assertThatThrownBy(() -> new FormSubmissionRepository().getAllByWeek("1")).isInstanceOf(LegacyPersistenceUnavailableException.class);
        assertThatThrownBy(() -> new FormScoreRecordRepository().findAll()).isInstanceOf(LegacyPersistenceUnavailableException.class);
    }

    @Test
    void oldDtosAreNotJpaEntities() {
        assertThat(com.isslab.se_form_backend.entity.StudentEntity.class.isAnnotationPresent(Entity.class)).isFalse();
        assertThat(com.isslab.se_form_backend.entity.PresenterGradeEntity.class.isAnnotationPresent(Entity.class)).isFalse();
        assertThat(com.isslab.se_form_backend.entity.ReviewerGradeEntity.class.isAnnotationPresent(Entity.class)).isFalse();
        assertThat(com.isslab.se_form_backend.entity.FormSubmissionEntity.class.isAnnotationPresent(Entity.class)).isFalse();
        assertThat(com.isslab.se_form_backend.entity.FormScoreRecordEntity.class.isAnnotationPresent(Entity.class)).isFalse();
    }
}

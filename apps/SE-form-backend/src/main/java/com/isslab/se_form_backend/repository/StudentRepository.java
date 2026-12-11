package com.isslab.se_form_backend.repository;

import com.isslab.se_form_backend.entity.StudentEntity;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Compile-time adapter only; no obsolete table is queried or written. */
@Deprecated
@Repository("legacyStudentRepository")
public class StudentRepository {
    public Optional<StudentEntity> getStudentByStudentId(String id) { throw new LegacyPersistenceUnavailableException(); }
    public Set<String> getAllStudentIds() { throw new LegacyPersistenceUnavailableException(); }
    public void deleteByStudentId(String id) { throw new LegacyPersistenceUnavailableException(); }
    public String getNameByStudentId(String id) { throw new LegacyPersistenceUnavailableException(); }
    public String getPasswordByStudentId(String id) { throw new LegacyPersistenceUnavailableException(); }
    public StudentEntity save(StudentEntity entity) { throw new LegacyPersistenceUnavailableException(); }
    public List<StudentEntity> saveAll(Iterable<StudentEntity> entities) { throw new LegacyPersistenceUnavailableException(); }
}

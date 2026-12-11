package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.StudentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StudentRepository extends JpaRepository<StudentEntity, String> {
    List<StudentEntity> findAllByClassType(Boolean classType);
}

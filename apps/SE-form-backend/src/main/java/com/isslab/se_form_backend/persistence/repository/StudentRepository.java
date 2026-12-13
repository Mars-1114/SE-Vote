package com.isslab.se_form_backend.persistence.repository;

import com.isslab.se_form_backend.persistence.entity.StudentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface StudentRepository extends JpaRepository<StudentEntity, String> {
    List<StudentEntity> findAllByClassType(Boolean classType);

    /** Insert-only semantics: a concurrent duplicate must never overwrite a profile. */
    @Modifying(flushAutomatically = true)
    @Query(value = "insert into student(student_id,name,class_type,email) values (:id,:name,:classType,:email) on conflict (student_id) do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("id") String id, @Param("name") String name,
                       @Param("classType") Boolean classType, @Param("email") String email);
}

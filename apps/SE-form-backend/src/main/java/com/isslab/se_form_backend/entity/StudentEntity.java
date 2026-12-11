package com.isslab.se_form_backend.entity;

import com.isslab.se_form_backend.model.ClassType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
/** Compile-only legacy DTO. The mapped T03 entities live in persistence.entity. */
@Deprecated
public class StudentEntity {
    private String studentId;

    private String name;
    private String email;
    private ClassType classType;
    private String password;
    private int classSkipped;
}

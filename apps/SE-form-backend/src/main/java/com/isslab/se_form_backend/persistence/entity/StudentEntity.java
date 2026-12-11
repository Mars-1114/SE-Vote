package com.isslab.se_form_backend.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "student")
public class StudentEntity {
    @Id
    @Column(name = "student_id", nullable = false)
    private String studentId;
    @Column(nullable = false)
    private String name;
    @Column(name = "class_type", nullable = false)
    private Boolean classType;
    @Column(nullable = false)
    private String email;
}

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
@Table(name = "reviewer")
public class ReviewerEntity {
    @Id
    @Column(name = "reviewer_id", nullable = false)
    private String reviewerId;
    @Column(name = "password_hashed", nullable = false)
    private String passwordHashed;
    @Builder.Default
    @Column(name = "is_qualified", nullable = false)
    private Boolean isQualified = true;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", referencedColumnName = "student_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_reviewer_student"))
    private StudentEntity student;

}

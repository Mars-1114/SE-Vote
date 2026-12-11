package com.isslab.se_form_backend.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "reviewer_grade")
@IdClass(ReviewerWeekId.class)
@Check(constraints = "week > 0 and (grade is null or (grade >= 0 and grade <= 100)) and (support_a is null or (support_a >= 0 and support_a <= 1)) and (support_c is null or (support_c >= 0 and support_c <= 1))")
public class ReviewerGradeEntity {
    @Id
    @Column(name = "reviewer_id", nullable = false)
    private String reviewerId;
    @Id
    @Column(nullable = false)
    private Integer week;
    @Column(name = "support_a")
    private Double supportA;
    @Column(name = "support_c")
    private Double supportC;
    private Double grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", referencedColumnName = "reviewer_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_reviewer_grade_reviewer"))
    private ReviewerEntity reviewer;
}

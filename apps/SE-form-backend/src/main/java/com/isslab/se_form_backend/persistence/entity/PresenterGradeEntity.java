package com.isslab.se_form_backend.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;
import com.isslab.se_form_backend.persistence.entity.id.PresenterWeekId;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "presenter_grade")
@IdClass(PresenterWeekId.class)
@Check(constraints = "week > 0 and (grade is null or (grade >= 0 and grade <= 100))")
public class PresenterGradeEntity {
    @Id
    @Column(name = "presenter_id", nullable = false)
    private String presenterId;
    @Id
    @Column(nullable = false)
    private Integer week;
    private Double grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(value = {
        @JoinColumn(name = "presenter_id", referencedColumnName = "presenter_id", insertable = false, updatable = false),
        @JoinColumn(name = "week", referencedColumnName = "week", insertable = false, updatable = false)
    }, foreignKey = @ForeignKey(name = "fk_presenter_grade_schedule"))
    private PresenterEntity presenter;
}

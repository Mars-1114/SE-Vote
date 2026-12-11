package com.isslab.se_form_backend.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;
import com.isslab.se_form_backend.persistence.entity.id.StudentWeekId;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "absence")
@IdClass(StudentWeekId.class)
@Check(constraints = "week > 0")
public class AbsenceEntity {
    @Id
    @Column(name = "student_id", nullable = false)
    private String studentId;
    @Id
    @Column(nullable = false)
    private Integer week;
    @Builder.Default
    @Column(nullable = false)
    private Boolean leave = false;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", referencedColumnName = "student_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_absence_student"))
    private StudentEntity student;

}

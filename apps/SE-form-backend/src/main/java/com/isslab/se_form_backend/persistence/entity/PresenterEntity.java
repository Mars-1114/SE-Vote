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
@Table(name = "presenter")
@IdClass(PresenterWeekId.class)
@Check(constraints = "week > 0 and present_order > 0")
public class PresenterEntity {
    @Id
    @Column(name = "presenter_id", nullable = false)
    private String presenterId;
    @Id
    @Column(nullable = false)
    private Integer week;
    @Column(name = "present_order", nullable = false)
    private Integer presentOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "presenter_id", referencedColumnName = "student_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_presenter_student"))
    private StudentEntity student;

}

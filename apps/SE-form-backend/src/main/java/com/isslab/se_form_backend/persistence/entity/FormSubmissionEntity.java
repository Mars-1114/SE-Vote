package com.isslab.se_form_backend.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;
import com.isslab.se_form_backend.persistence.entity.id.ReviewerWeekId;
import com.isslab.se_form_backend.util.CourseTime;
import org.hibernate.annotations.TimeZoneStorage;
import org.hibernate.annotations.TimeZoneStorageType;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "form_submission")
@IdClass(ReviewerWeekId.class)
@Check(constraints = "week > 0 and ((best_presenter_id is null and worst_presenter_id is null) or (best_presenter_id is not null and worst_presenter_id is not null and best_presenter_id <> worst_presenter_id))")
public class FormSubmissionEntity {
    @Id
    @Column(name = "reviewer_id", nullable = false)
    private String reviewerId;
    @Id
    @Column(nullable = false)
    private Integer week;
    @Column(name = "best_presenter_id")
    private String bestPresenterId;
    @Column(name = "worst_presenter_id")
    private String worstPresenterId;
    @Builder.Default
    @Column(nullable = false, length = 200)
    private String comment = "";
    @TimeZoneStorage(TimeZoneStorageType.NATIVE)
    @Column(name = "submission_date_time", nullable = false, columnDefinition = "timestamp(0) with time zone")
    private OffsetDateTime submissionDateTime;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", referencedColumnName = "reviewer_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_submission_reviewer"))
    private ReviewerEntity reviewer;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(value = {
        @JoinColumn(name = "best_presenter_id", referencedColumnName = "presenter_id", insertable = false, updatable = false),
        @JoinColumn(name = "week", referencedColumnName = "week", insertable = false, updatable = false)
    }, foreignKey = @ForeignKey(name = "fk_submission_best"))
    private PresenterEntity bestPresenter;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(value = {
        @JoinColumn(name = "worst_presenter_id", referencedColumnName = "presenter_id", insertable = false, updatable = false),
        @JoinColumn(name = "week", referencedColumnName = "week", insertable = false, updatable = false)
    }, foreignKey = @ForeignKey(name = "fk_submission_worst"))
    private PresenterEntity worstPresenter;

    public OffsetDateTime getSubmissionDateTime() {
        return submissionDateTime == null ? null : submissionDateTime.withOffsetSameInstant(CourseTime.OFFSET);
    }

    @PrePersist
    @PreUpdate
    private void normalizeTimestamp() {
        if (submissionDateTime != null) {
            submissionDateTime = submissionDateTime.withOffsetSameInstant(CourseTime.OFFSET).truncatedTo(ChronoUnit.SECONDS);
        }
    }
}

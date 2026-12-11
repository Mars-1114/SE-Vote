package com.isslab.se_form_backend.entity;

import com.isslab.se_form_backend.entity.id.ReviewerGradeEntityId;
import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
/** Compile-only legacy DTO. The mapped T03 entities live in persistence.entity. */
@Deprecated
public class ReviewerGradeEntity {
    private String reviewerId;
    private String presenterId;
    private String week;

    private double grade;
}


